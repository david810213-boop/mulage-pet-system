package com.petgrooming.pet_system.interceptor;

import com.petgrooming.pet_system.service.RateLimiter;
import com.petgrooming.pet_system.utils.PiiMasker;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;

/**
 * 公開端點依來源 IP 限流，擋掉換帳號猜密碼、拿電話號碼列舉會員。
 * 與既有的「單一帳號登入鎖定」「單一 LINE 帳號查詢次數」互補：那兩個擋不住一直換帳號的人。
 *
 * 電信業者與店內 Wi-Fi 會讓很多人共用一個 IP，上限不能太低；
 * /api/line/login 每開一頁 LIFF 就會呼叫一次，上限要更寬。
 */
@Component
@Slf4j
public class RateLimitInterceptor implements HandlerInterceptor {

    private static final String MESSAGE = "操作太頻繁，請稍後再試；如有急事請直接聯絡店家";

    private static final String ERROR_PAGE = """
            <!doctype html>
            <html lang="zh-TW"><head><meta charset="UTF-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0">
            <title>操作太頻繁 | 慕沐村 Mulage pet</title></head>
            <body style="font-family:'Noto Sans TC','PingFang TC','Microsoft JhengHei',sans-serif;padding:32px 16px;color:#2b2b2b;">
            <h2 style="margin:0 0 12px;">操作太頻繁</h2>
            <p>短時間內嘗試次數太多，請 10 分鐘後再試。</p>
            <p><a href="/auth/login">回登入頁</a></p>
            </body></html>
            """;

    private record Rule(int max, Duration window) {
    }

    private final RateLimiter rateLimiter;
    private final boolean enabled;
    private final String clientIpHeader;
    private final Map<String, Rule> rules;

    public RateLimitInterceptor(RateLimiter rateLimiter,
            @Value("${app.rate-limit.enabled}") boolean enabled,
            @Value("${app.rate-limit.client-ip-header}") String clientIpHeader,
            @Value("${app.rate-limit.sensitive-per-10-min}") int sensitivePer10Min,
            @Value("${app.rate-limit.line-login-per-10-min}") int lineLoginPer10Min) {
        this.rateLimiter = rateLimiter;
        this.enabled = enabled;
        this.clientIpHeader = clientIpHeader;
        Rule sensitive = new Rule(sensitivePer10Min, Duration.ofMinutes(10));
        this.rules = Map.of(
                "/auth/login/submit", sensitive,
                "/api/line/bind", sensitive,
                "/api/line/member-lookup", sensitive,
                "/api/line/claim-by-phone", sensitive,
                "/api/line/login", new Rule(lineLoginPer10Min, Duration.ofMinutes(10)));
    }

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                             @NonNull Object handler) throws IOException {
        if (!enabled || !"POST".equals(request.getMethod())) {
            return true;
        }
        // 用解碼、去掉 ;參數 後的路徑比對，否則改寫網址（例如 %6Cogin）就能繞過
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        Rule rule = rules.get(path);
        if (rule == null) {
            return true;
        }
        String ip = clientIp(request);
        if (rateLimiter.tryAcquire(path + "|" + ip, rule.max(), rule.window())) {
            return true;
        }
        log.warn("[限流] {} 來源 {} 超過 {} 次／{} 分鐘", path, PiiMasker.singleLine(ip), rule.max(),
                rule.window().toMinutes());
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(rule.window().toSeconds()));
        if (path.startsWith("/api/")) {
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"status\":429,\"code\":\"TOO_MANY_REQUESTS\",\"detail\":\"" + MESSAGE
                    + "\",\"message\":\"" + MESSAGE + "\"}");
        } else {
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write(ERROR_PAGE);
        }
        return false;
    }

    /** Railway 的公開入口會覆寫 X-Real-IP，外部無法偽造；沒有這個標頭（本機）就用連線來源。 */
    private String clientIp(HttpServletRequest request) {
        String fromProxy = clientIpHeader.isBlank() ? null : request.getHeader(clientIpHeader);
        return fromProxy == null || fromProxy.isBlank() ? request.getRemoteAddr() : fromProxy.trim();
    }
}
