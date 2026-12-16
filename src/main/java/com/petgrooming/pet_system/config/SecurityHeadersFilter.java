package com.petgrooming.pet_system.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 所有回應加上安全標頭。LIFF 頁面與後台共用同一份規則：LIFF 在 LINE 內是整頁開啟、不是放在 iframe，
 * 所以 frame-ancestors 可以全部擋掉。
 *
 * script-src 保留 'unsafe-inline'：頁面有大量內嵌腳本與 onclick，改成 nonce 要逐頁重寫。
 * 這份規則的作用是限制「腳本能從哪裡載入、資料能送到哪裡」，內嵌腳本的 XSS 仍靠輸出跳脫防護。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityHeadersFilter extends OncePerRequestFilter {

    // LIFF SDK 從 static.line-scdn.net 載入，執行時會再呼叫 api.line.me、liffsdk.line-scdn.net 等網域
    private static final String LINE_HOSTS = "https://*.line.me https://*.line-scdn.net https://*.line-apps.com";

    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self' 'unsafe-inline' https://*.line-scdn.net",
            "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
            "font-src 'self' data: https://fonts.gstatic.com",
            "img-src 'self' data: blob: https://res.cloudinary.com https://*.line-scdn.net",
            "connect-src 'self' " + LINE_HOSTS,
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    // 不加 includeSubDomains：店家子網域可能接其他服務，不一定都有 HTTPS
    static final String STRICT_TRANSPORT_SECURITY = "max-age=31536000";

    /** 緊急開關：CSP 擋到 LIFF 功能時，設成只回報不阻擋，不用改程式重新部署。 */
    private final String cspHeaderName;

    public SecurityHeadersFilter(@Value("${app.csp-report-only}") boolean cspReportOnly) {
        super();
        this.cspHeaderName = cspReportOnly ? "Content-Security-Policy-Report-Only" : "Content-Security-Policy";
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        response.setHeader(cspHeaderName, CONTENT_SECURITY_POLICY);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        response.setHeader("Permissions-Policy", "camera=(self), microphone=(), geolocation=(), payment=()");
        if (isHttps(request)) {
            response.setHeader("Strict-Transport-Security", STRICT_TRANSPORT_SECURITY);
        }
        chain.doFilter(request, response);
    }

    /** HTTPS 在 Railway 的代理層結束，程式收到的是 HTTP，要看代理加上的標頭；本機 http 開發不送 HSTS。 */
    private static boolean isHttps(HttpServletRequest request) {
        return request.isSecure() || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto"));
    }
}
