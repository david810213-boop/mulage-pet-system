package com.petgrooming.pet_system.interceptor;

import com.petgrooming.pet_system.dto.StoreInfo;
import com.petgrooming.pet_system.service.StoreProfileService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** 店家沒有使用員工積分時，績效、獎金與待補經手人的頁面一律導回首頁（選單上本來就沒有連結）。員工 KPI 另外看店家有沒有使用。 */
@Component
@RequiredArgsConstructor
public class PointsFeatureInterceptor implements HandlerInterceptor {

    private static final List<String> KPI_PATHS = List.of("/admin/staff-kpi", "/admin/performance/my-kpi");

    private final StoreProfileService storeProfileService;

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                             @NonNull Object handler) throws IOException {
        StoreInfo store = storeProfileService.current();
        boolean kpiPage = KPI_PATHS.stream().anyMatch(request.getRequestURI()::startsWith);
        if (kpiPage ? store.isStaffKpiEnabled() : store.isPointsEnabled()) {
            return true;
        }
        response.sendRedirect(request.getRequestURI().startsWith("/m/") ? "/m/" : "/dashboard");
        return false;
    }
}
