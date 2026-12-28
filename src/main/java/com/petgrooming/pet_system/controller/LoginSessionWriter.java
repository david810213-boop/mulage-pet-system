package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.utils.CookieUtils;
import com.petgrooming.pet_system.utils.JwtUtils;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * 員工網頁登入狀態：簽發 JWT 與 CSRF token 並寫進 Cookie。
 * 登入、切換使用者、改完初始密碼都要重新簽發，集中在這裡避免其中一處漏帶欄位。
 */
@Component
@RequiredArgsConstructor
class LoginSessionWriter {

    private static final long MAX_AGE_SECONDS = 86400;

    private final JwtUtils jwtUtils;

    // 正式環境（HTTPS）務必在 Railway 環境變數設 COOKIE_SECURE=true；
    // 本機開發用 http://localhost 測試時保持預設 false，否則瀏覽器不會送出這個 Cookie，登入會直接失效。
    @Value("${COOKIE_SECURE:false}")
    private boolean cookieSecure;

    /** CSRF token 內嵌進 JWT，同時另存一個前端可讀的 Cookie，寫入請求要帶上這個值（見 CsrfInterceptor）。 */
    void start(HttpServletResponse response, User user) {
        String csrfToken = UUID.randomUUID().toString();
        write(response, jwtUtils.generateStaffToken(user.getUsername(), user.getRole().name(), csrfToken,
                user.isMustChangePassword(), user.getSessionVersion()), csrfToken, MAX_AGE_SECONDS);
    }

    /** 同名、時效為 0 的 Cookie 會讓瀏覽器刪除登入狀態；其他屬性要跟寫入時一致才比對得到。 */
    void clear(HttpServletResponse response) {
        write(response, "", "", 0);
    }

    private void write(HttpServletResponse response, String token, String csrfToken, long maxAge) {
        response.addHeader("Set-Cookie", CookieUtils.buildJwtCookieHeader("JWT_TOKEN", token, maxAge, cookieSecure));
        response.addHeader("Set-Cookie",
                CookieUtils.buildReadableCookieHeader("XSRF-TOKEN", csrfToken, maxAge, cookieSecure));
    }
}
