package com.petgrooming.pet_system.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.ChangePasswordRequest;
import com.petgrooming.pet_system.dto.ResetPasswordRequest;
import com.petgrooming.pet_system.exception.MemberException;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.service.UserService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 停用、換角色、改密碼後，之前發出的登入憑證立即失效或改用新權限。 */
class SessionRevocationTest extends IntegrationTestBase {

    private static final String ADMIN_API = "/api/admin/users";
    private static final String OLD = "old-password";

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private UserService userService;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void deactivatedAdminIsLoggedOutAndCannotReactivateThemselves() throws Exception {
        User boss = testData.admin();
        User leaver = testData.admin();
        Cookie session = WebLogin.cookie(jwtUtils, leaver);
        mvc.perform(get(ADMIN_API).cookie(session)).andExpect(status().isOk());

        userService.setStaffActive(leaver.getId(), false, boss);

        mvc.perform(get(ADMIN_API).cookie(session)).andExpect(status().isUnauthorized());
        mvc.perform(WebLogin.as(jwtUtils, leaver, post("/admin/staff/" + leaver.getId() + "/activate")))
                .andExpect(header().string("Location", startsWith("/auth/login")));
        assertThat(userRepository.findById(leaver.getId()).orElseThrow().isActiveAccount()).isFalse();

        userService.setStaffActive(leaver.getId(), true, boss);
        mvc.perform(get(ADMIN_API).cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void demotedAdminLosesAdminAccessRightAway() throws Exception {
        User boss = testData.admin();
        User admin = testData.admin();
        Cookie session = WebLogin.cookie(jwtUtils, admin);

        userService.setStaffAdmin(admin.getId(), false, boss);

        mvc.perform(get("/admin/performance/monthly").cookie(session)).andExpect(redirectedUrl("/dashboard?error=forbidden"));
    }

    @Test
    void resettingPasswordRevokesSessionsAndPin() throws Exception {
        User staff = testData.staff();
        staff.setSwitchPin(passwordEncoder.encode("1234"));
        userRepository.save(staff);
        Cookie session = WebLogin.cookie(jwtUtils, staff);
        ResetPasswordRequest req = new ResetPasswordRequest();
        req.setNewPassword("brand-new-password");

        userService.resetPassword(staff.getId(), req);

        mvc.perform(get("/dashboard").cookie(session)).andExpect(header().string("Location", startsWith("/auth/login")));
        assertThat(userRepository.findById(staff.getId()).orElseThrow().getSwitchPin()).isNull();
    }

    @Test
    void changingPasswordKeepsThisDeviceAndLogsOutOthers() throws Exception {
        for (String page : new String[] {"/account/password", "/m/account/password"}) {
            User staff = staffWithPassword();
            Cookie otherDevice = WebLogin.cookie(jwtUtils, staff);

            String issued = mvc.perform(WebLogin.as(jwtUtils, staff, post(page)).param("oldPassword", OLD)
                            .param("newPassword", "brand-new-password").param("confirmPassword", "brand-new-password"))
                    .andReturn().getResponse().getHeaders("Set-Cookie").stream()
                    .filter(h -> h.startsWith("JWT_TOKEN=")).findFirst().orElseThrow();
            Cookie thisDevice = new Cookie("JWT_TOKEN", issued.substring("JWT_TOKEN=".length(), issued.indexOf(';')));

            mvc.perform(get("/dashboard").cookie(thisDevice)).andExpect(status().isOk());
            mvc.perform(get("/dashboard").cookie(otherDevice))
                    .andExpect(header().string("Location", startsWith("/auth/login")));
        }
    }

    @Test
    void currentPasswordCannotBeGuessedWithoutLimitAndShortPasswordsAreRejected() {
        User staff = staffWithPassword();
        assertThatThrownBy(() -> change(staff, OLD, "1234567")).hasMessageContaining("至少需要 8 個字元");
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> change(staff, "wrong", "brand-new-password")).hasMessageContaining("目前密碼不正確");
        }
        assertThatThrownBy(() -> change(staff, OLD, "brand-new-password"))
                .isInstanceOf(MemberException.class).hasMessageContaining("次數太多");
    }

    /** 沒有設定 JWT_SECRET 時每次啟動用不同的隨機密鑰，不能有寫在程式碼裡的固定密鑰。 */
    @Test
    void missingSecretFallsBackToARandomKey() {
        JwtUtils first = withoutSecret();
        String token = first.generateToken("admin@pet.com", "ADMIN");

        assertThat(first.parseToken(token)).isNotNull();
        assertThat(withoutSecret().parseToken(token)).isNull();
    }

    private static JwtUtils withoutSecret() {
        JwtUtils utils = new JwtUtils();
        ReflectionTestUtils.setField(utils, "secretString", "");
        utils.init();
        return utils;
    }

    private User staffWithPassword() {
        User staff = testData.staff();
        staff.setPassword(passwordEncoder.encode(OLD));
        return userRepository.save(staff);
    }

    private void change(User user, String oldPassword, String newPassword) {
        ChangePasswordRequest req = new ChangePasswordRequest();
        req.setOldPassword(oldPassword);
        req.setNewPassword(newPassword);
        userService.changePassword(user.getUsername(), req);
    }
}
