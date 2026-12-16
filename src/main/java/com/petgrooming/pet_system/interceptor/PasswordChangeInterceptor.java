package com.petgrooming.pet_system.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 還沒改掉初始密碼的帳號，登入後只能開改密碼頁。
 * 狀態寫在 JWT 裡（有簽章、無法竄改），不用每個請求都查資料庫；改完密碼會重新簽發不帶這個狀態的 token。
 */
@Component
public class PasswordChangeInterceptor implements HandlerInterceptor {

    /** LoginInterceptor 從 JWT 讀出來寫入的 request 屬性。 */
    public static final String REQUIRED_ATTRIBUTE = "tokenPasswordChangeRequired";

    private static final String CHANGE_PASSWORD_PATH = "/account/password";

    // desktop=1：手機不要再被導去 /m/account，那一頁同樣會被這裡擋下，形成無限重新導向
    private static final String REDIRECT_TARGET = CHANGE_PASSWORD_PATH + "?desktop=1";

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                             @NonNull Object handler) throws IOException {
        if (!Boolean.TRUE.equals(request.getAttribute(REQUIRED_ATTRIBUTE))
                || CHANGE_PASSWORD_PATH.equals(request.getRequestURI())) {
            return true;
        }
        if (request.getRequestURI().startsWith("/api/")) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"status\":403,\"code\":\"FORBIDDEN\",\"detail\":\"請先修改初始密碼\","
                    + "\"message\":\"請先修改初始密碼\"}");
        } else {
            response.sendRedirect(REDIRECT_TARGET);
        }
        return false;
    }
}
