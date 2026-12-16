package com.petgrooming.pet_system.interceptor;

import com.petgrooming.pet_system.service.StoreProfileService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** 店家沒有使用員工積分時，績效、獎金與待補經手人的頁面一律導回首頁（選單上本來就沒有連結）。 */
@Component
@RequiredArgsConstructor
public class PointsFeatureInterceptor implements HandlerInterceptor {

    private final StoreProfileService storeProfileService;

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                             @NonNull Object handler) throws IOException {
        if (storeProfileService.current().isPointsEnabled()) {
            return true;
        }
        response.sendRedirect(request.getRequestURI().startsWith("/m/") ? "/m/" : "/dashboard");
        return false;
    }
}
