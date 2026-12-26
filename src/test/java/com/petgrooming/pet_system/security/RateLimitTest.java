package com.petgrooming.pet_system.security;

import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 公開端點依 IP 限流：換帳號也擋得住；不同 IP 互不影響。各測試用不同 IP，避免互相消耗額度。 */
class RateLimitTest extends IntegrationTestBase {

    private static final int LIMIT = 30;

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void loginWithDifferentAccountsFromSameIpIsBlocked() throws Exception {
        for (int i = 0; i < LIMIT; i++) {
            mvc.perform(post("/auth/login/submit").header("X-Real-IP", "198.51.100.1")
                            .param("username", "nobody" + i + "@test.local").param("password", "wrong-password"))
                    .andExpect(status().is3xxRedirection());
        }
        mvc.perform(post("/auth/login/submit").header("X-Real-IP", "198.51.100.1")
                        .param("username", "other@test.local").param("password", "wrong-password"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "600"))
                .andExpect(content().string(containsString("操作太頻繁")));
        mvc.perform(post("/auth/login/submit").header("X-Real-IP", "198.51.100.2")
                        .param("username", "other@test.local").param("password", "wrong-password"))
                .andExpect(status().is3xxRedirection());
    }

    /** 每個 LINE 帳號只能查 5 次，但換很多帳號仍可列舉電話，所以同一 IP 另外有上限。 */
    @Test
    void memberLookupAcrossAccountsFromSameIpIsBlocked() throws Exception {
        for (int i = 0; i < LIMIT; i++) {
            mvc.perform(lookup(lineCustomer())).andExpect(status().isOk());
        }
        mvc.perform(lookup(lineCustomer()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    /** 改寫網址（百分號編碼、;參數）會到同一個端點，不能因此不計次數。 */
    @Test
    void rewrittenPathsCountTowardTheSameLimit() throws Exception {
        for (int i = 0; i < LIMIT; i++) {
            mvc.perform(loginAt("/auth/%6Cogin/submit")).andExpect(status().is3xxRedirection());
        }
        mvc.perform(loginAt("/auth/login/submit;x=1")).andExpect(status().isTooManyRequests());
        mvc.perform(loginAt("/auth/login/submit")).andExpect(status().isTooManyRequests());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder loginAt(String path) {
        return post(java.net.URI.create(path)).header("X-Real-IP", "198.51.100.4")
                .param("username", "nobody@test.local").param("password", "wrong-password");
    }

    private User lineCustomer() {
        User customer = testData.customer();
        customer.setLineUserId("U" + customer.getId());
        return userRepository.save(customer);
    }

    @Test
    void switchUserPinIsLimitedEvenWithCorrectPinAfterwards() throws Exception {
        User staff = testData.staff();
        User admin = testData.admin();
        admin.setSwitchPin(passwordEncoder.encode("4321"));
        userRepository.save(admin);
        for (int i = 0; i < 5; i++) {
            mvc.perform(switchTo(staff, admin, "0000")).andExpect(flash().attribute("errorMsg", containsString("PIN 碼錯誤")));
        }
        mvc.perform(switchTo(staff, admin, "4321"))
                .andExpect(flash().attribute("errorMsg", containsString("嘗試次數太多")))
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder switchTo(
            User operator, User target, String pin) {
        return WebLogin.as(jwtUtils, operator, post("/auth/switch-user"))
                .param("targetUserId", target.getId().toString()).param("pin", pin);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder lookup(User customer) {
        return post("/api/line/member-lookup").header("X-Real-IP", "198.51.100.3")
                .header("Authorization", "Bearer " + jwtUtils.generateToken(customer.getUsername(), customer.getRole().name()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"0900000000\"}");
    }
}
