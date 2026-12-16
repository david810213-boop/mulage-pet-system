package com.petgrooming.pet_system.security;

import com.petgrooming.pet_system.config.SecurityHeadersFilter;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

/** 登入頁、LIFF 靜態頁、API 的回應都要帶安全標頭。 */
class SecurityHeadersTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private SecurityHeadersFilter securityHeadersFilter;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityHeadersFilter).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/auth/login", "/liff/booking.html", "/api/me"})
    void everyResponseHasSecurityHeaders(String path) throws Exception {
        mvc.perform(get(path).header("X-Forwarded-Proto", "https"))
                .andExpect(header().string("Content-Security-Policy", allOf(
                        containsString("frame-ancestors 'none'"),
                        containsString("object-src 'none'"),
                        containsString("script-src 'self' 'unsafe-inline' https://*.line-scdn.net"),
                        containsString("connect-src 'self' https://*.line.me"))))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Strict-Transport-Security", "max-age=31536000"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/auth/login"})
    void plainHttpDoesNotSendHsts(String path) throws Exception {
        mvc.perform(get(path)).andExpect(header().doesNotExist("Strict-Transport-Security"));
    }
}
