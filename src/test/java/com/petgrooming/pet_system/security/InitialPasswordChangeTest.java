package com.petgrooming.pet_system.security;

import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.utils.JwtUtils;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 用初始密碼登入的管理員，改密碼之前不能做任何事。 */
class InitialPasswordChangeTest extends IntegrationTestBase {

    private static final String INITIAL = "initial-password-1";
    private static final String NEW_PASSWORD = "brand-new-password-2";
    private static final String IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) Mobile/15E148";

    @Autowired private WebApplicationContext context;
    @Autowired private TestData testData;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtils jwtUtils;

    private MockMvc mvc;
    private User admin;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        admin = testData.admin();
        admin.setPassword(passwordEncoder.encode(INITIAL));
        admin.setMustChangePassword(true);
        admin = userRepository.save(admin);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/dashboard", "/m/", "/admin/home", "/auth/switch-user", "/account/pin"})
    void otherPagesRedirectToChangePassword(String path) throws Exception {
        mvc.perform(get(path).cookie(login(INITIAL))).andExpect(redirectedUrl("/account/password?desktop=1"));
    }

    @Test
    void apiIsForbidden() throws Exception {
        mvc.perform(get("/api/admin/users").cookie(login(INITIAL)))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("請先修改初始密碼")));
    }

    @Test
    void phoneCanOpenThePageWithoutRedirectLoop() throws Exception {
        mvc.perform(get("/account/password?desktop=1").param("desktop", "1").header("User-Agent", IPHONE).cookie(login(INITIAL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("請先換掉初始密碼")));
    }

    @Test
    void weakOrSamePasswordIsRejected() throws Exception {
        mvc.perform(change(login(INITIAL), INITIAL, "short")).andExpect(status().isOk())
                .andExpect(content().string(containsString("新密碼至少要 12 個字元")));
        mvc.perform(change(login(INITIAL), INITIAL, INITIAL)).andExpect(status().isOk())
                .andExpect(content().string(containsString("不能跟初始密碼相同")));
        assertThat(userRepository.findById(admin.getId()).orElseThrow().isMustChangePassword()).isTrue();
    }

    @Test
    void changingPasswordUnlocksTheSystem() throws Exception {
        MockHttpServletResponse changed = mvc.perform(change(login(INITIAL), INITIAL, NEW_PASSWORD))
                .andExpect(redirectedUrl("/dashboard")).andReturn().getResponse();
        mvc.perform(get("/dashboard").cookie(jwtCookie(changed))).andExpect(status().isOk());
        mvc.perform(get("/dashboard").cookie(login(NEW_PASSWORD))).andExpect(status().isOk());
    }

    @Test
    void loginDoesNotRedirectToOtherSites() throws Exception {
        for (String evil : new String[]{"//evil.test", "/\\evil.test", "https://evil.test", "evil.test"}) {
            mvc.perform(post("/auth/login/submit").header("X-Real-IP", "198.51.100.10").param("username", admin.getUsername())
                    .param("password", INITIAL).param("redirect", evil)).andExpect(redirectedUrl("/dashboard"));
        }
        mvc.perform(post("/auth/login/submit").header("X-Real-IP", "198.51.100.10").param("username", admin.getUsername())
                .param("password", INITIAL).param("redirect", "/appointments")).andExpect(redirectedUrl("/appointments"));
    }

    private Cookie login(String password) throws Exception {
        return jwtCookie(mvc.perform(post("/auth/login/submit").header("X-Real-IP", "198.51.100.10")
                .param("username", admin.getUsername()).param("password", password))
                .andExpect(redirectedUrl("/dashboard")).andReturn().getResponse());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder change(
            Cookie jwt, String oldPassword, String newPassword) {
        String csrf = jwtUtils.parseToken(jwt.getValue()).get("csrf", String.class);
        return post("/account/password").cookie(jwt).param("_csrf", csrf).param("oldPassword", oldPassword)
                .param("newPassword", newPassword).param("confirmPassword", newPassword);
    }

    private static Cookie jwtCookie(MockHttpServletResponse response) {
        String header = response.getHeaders("Set-Cookie").stream()
                .filter(h -> h.startsWith("JWT_TOKEN=")).findFirst().orElseThrow();
        return new Cookie("JWT_TOKEN", header.substring("JWT_TOKEN=".length(), header.indexOf(';')));
    }
}
