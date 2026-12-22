package com.petgrooming.pet_system.config;

import com.petgrooming.pet_system.interceptor.CsrfInterceptor;
import com.petgrooming.pet_system.interceptor.DeprecatedApiInterceptor;
import com.petgrooming.pet_system.interceptor.LoginInterceptor;
import com.petgrooming.pet_system.interceptor.MobileRedirectInterceptor;
import com.petgrooming.pet_system.interceptor.PasswordChangeInterceptor;
import com.petgrooming.pet_system.interceptor.PointsFeatureInterceptor;
import com.petgrooming.pet_system.interceptor.RateLimitInterceptor;
import com.petgrooming.pet_system.interceptor.RoleInterceptor;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * 攔截順序：
 * order(0) RateLimitInterceptor → 登入、新客報到、認領等公開端點依 IP 限流
 * order(1) LoginInterceptor → 確認是否登入
 * order(2) PasswordChangeInterceptor → 還沒改初始密碼的帳號只能開改密碼頁
 * order(3) RoleInterceptor → 確認角色是否有權限（讀 @RequireRole）
 * order(4) CsrfInterceptor → 以 Cookie 登入的寫入請求確認 CSRF token 是否正確（標 @SkipCsrf 的略過）
 * order(5) PointsFeatureInterceptor → 店家沒有使用員工積分時，績效相關頁面導回首頁
 * order(6) MobileRedirectInterceptor → 員工用手機開啟有手機版的頁面時，
 *          自動導向 /m 底下的對應頁面
 */
@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

        private final RateLimitInterceptor rateLimitInterceptor;
        private final LoginInterceptor loginInterceptor;
        private final PasswordChangeInterceptor passwordChangeInterceptor;
        private final RoleInterceptor roleInterceptor;
        private final CsrfInterceptor csrfInterceptor;
        private final PointsFeatureInterceptor pointsFeatureInterceptor;
        private final MobileRedirectInterceptor mobileRedirectInterceptor;
        private final DeprecatedApiInterceptor deprecatedApiInterceptor;
        private final CurrentUserArgumentResolver currentUserArgumentResolver;

        @Override
        public void addArgumentResolvers(@NonNull List<HandlerMethodArgumentResolver> resolvers) {
                resolvers.add(currentUserArgumentResolver);
        }

        // ngrok 免費版會在第一次訪問時顯示安全警告頁面，加上這個 header 讓 ngrok 跳過該頁面
        // 讓 LIFF webview 能直接載入頁面，不被中途攔截
        @Bean
        public FilterRegistrationBean<Filter> ngrokSkipWarningFilter() {
                FilterRegistrationBean<Filter> bean = new FilterRegistrationBean<>();
                bean.setFilter((ServletRequest req, ServletResponse res, FilterChain chain) -> {
                        ((HttpServletResponse) res).setHeader("ngrok-skip-browser-warning", "true");
                        chain.doFilter(req, res);
                });
                bean.addUrlPatterns("/*");
                bean.setOrder(1);
                return bean;
        }

        // 員工手機版 PWA 的 service worker 檔案放在 /pwa/sw.js，
        // 預設只能控制 /pwa/ 底下的頁面；加上這個 header，允許它控制 /m/ 底下的手機版頁面。
        @Bean
        public FilterRegistrationBean<Filter> serviceWorkerScopeFilter() {
                FilterRegistrationBean<Filter> bean = new FilterRegistrationBean<>();
                bean.setFilter((ServletRequest req, ServletResponse res, FilterChain chain) -> {
                        HttpServletResponse httpRes = (HttpServletResponse) res;
                        httpRes.setHeader("Service-Worker-Allowed", "/m/");
                        httpRes.setHeader("Cache-Control", "no-cache");
                        chain.doFilter(req, res);
                });
                bean.addUrlPatterns("/pwa/sw.js");
                bean.setOrder(2);
                return bean;
        }

        // LIFF 頁面是靜態 HTML，Spring 預設不送 Cache-Control，LINE 內建瀏覽器會依 Last-Modified
        // 自行推估快取時間，部署後仍顯示舊版頁面（新版 API 回傳的新狀態在舊頁面上顯示不出來）。
        // no-cache 讓瀏覽器每次都先向伺服器確認，沒有變動時回 304，不用重新下載。
        @Bean
        public FilterRegistrationBean<Filter> liffNoCacheFilter() {
                FilterRegistrationBean<Filter> bean = new FilterRegistrationBean<>();
                bean.setFilter((ServletRequest req, ServletResponse res, FilterChain chain) -> {
                        ((HttpServletResponse) res).setHeader("Cache-Control", "no-cache");
                        chain.doFilter(req, res);
                });
                bean.addUrlPatterns("/liff/*");
                bean.setOrder(3);
                return bean;
        }

        // 打開網站根目錄（不帶任何路徑）時，導向後台首頁；
        // 未登入的話會照常被 LoginInterceptor 攔截、轉去登入頁，行為跟直接打 /dashboard 一致。
        @Override
        public void addViewControllers(@NonNull ViewControllerRegistry registry) {
                registry.addRedirectViewController("/", "/dashboard");
        }

        @Override
        public void addInterceptors(@NonNull InterceptorRegistry registry) {

                // 0. 舊 API 路徑使用紀錄（只記 log，不擋請求）
                registry.addInterceptor(deprecatedApiInterceptor)
                                .addPathPatterns("/api/**")
                                .order(0);

                // 0. 公開端點限流，在登入檢查之前，未登入的請求也要算
                registry.addInterceptor(rateLimitInterceptor)
                                .addPathPatterns("/auth/**", "/api/line/**")
                                .order(0);

                // 1. 登入檢查（優先，所有路徑）
                registry.addInterceptor(loginInterceptor)
                                .addPathPatterns("/**")
                                .excludePathPatterns(
                                                "/auth/login",
                                                "/auth/login/submit",
                                                "/auth/register",
                                                "/auth/register/submit",
                                                "/auth/logout",
                                                "/api/line/login",
                                                "/api/line/bind",
                                                "/test/**",
                                                "/liff/**",
                                                "/css/**",
                                                "/js/**",
                                                "/images/**",
                                                "/static/**",
                                                "/pwa/**",
                                                "/actuator/**",
                                                "/error",
                                                "/favicon.ico")
                                .order(1);

                // 2. 還沒改初始密碼的帳號，只能開改密碼頁
                registry.addInterceptor(passwordChangeInterceptor)
                                .addPathPatterns("/**")
                                .order(2);

                // 3. 角色權限（在登入檢查之後）
                // 攔截全部路徑，只對有 @RequireRole 的 Controller 方法生效
                registry.addInterceptor(roleInterceptor)
                                .addPathPatterns("/**")
                                .excludePathPatterns(
                                                "/auth/**",
                                                "/api/line/login",
                                                "/api/line/bind",
                                                "/test/**",
                                                "/liff/**",
                                                "/css/**", "/js/**", "/images/**", "/static/**", "/pwa/**",
                                                "/actuator/**",
                                                "/error", "/favicon.ico")
                                .order(3);

                // 4. CSRF Token 驗證（在登入/角色檢查之後）
                // 登入、註冊不經過 LoginInterceptor，沒有登入狀態，CsrfInterceptor 會自動略過；
                // /auth/switch-user 是已登入的操作，要檢查
                // 攔截全部路徑，以 Cookie 登入的 POST／PUT／PATCH／DELETE 一律檢查（標 @SkipCsrf 的除外）
                registry.addInterceptor(csrfInterceptor)
                                .addPathPatterns("/**")
                                .excludePathPatterns(
                                                "/api/line/login",
                                                "/api/line/bind",
                                                "/test/**",
                                                "/liff/**",
                                                "/css/**", "/js/**", "/images/**", "/static/**", "/pwa/**",
                                                "/actuator/**",
                                                "/error", "/favicon.ico")
                                .order(4);

                // 5. 店家沒有使用員工積分時，績效與待補經手人的頁面不開放
                registry.addInterceptor(pointsFeatureInterceptor)
                                .addPathPatterns("/admin/performance/**", "/admin/retail-report/**", "/m/perf/**", "/m/operators/**")
                                .order(5);

                // 6. 員工手機版自動導向（在登入檢查之後，才讀得到角色）
                // 只對 GET 且在對照表裡的網頁版路徑生效，其餘請求直接放行
                registry.addInterceptor(mobileRedirectInterceptor)
                                .addPathPatterns("/**")
                                .excludePathPatterns(
                                                "/auth/**",
                                                "/api/**",
                                                "/m/**",
                                                "/test/**",
                                                "/liff/**",
                                                "/css/**", "/js/**", "/images/**", "/static/**", "/pwa/**",
                                                "/actuator/**",
                                                "/error", "/favicon.ico")
                                .order(6);
        }
}
