package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.export.ExcelSupport;
import com.petgrooming.pet_system.export.StaffKpiExcel;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.StaffKpiService;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** 員工 KPI：管理員看全部與匯出，員工只看自己的。預設期間是本月 1 號到今天。 */
@Controller
@RequiredArgsConstructor
public class StaffKpiMvcController {

    private final StaffKpiService staffKpiService;

    @RequireRole(UserRole.ADMIN)
    @GetMapping("/admin/staff-kpi")
    public String report(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         Model model, @CurrentUser User user) {
        LocalDate today = LocalDate.now();
        model.addAttribute("user", user);
        model.addAttribute("today", today);
        model.addAttribute("report", staffKpiService.report(startOf(from, today), endOf(to, today)));
        return "admin/staff-kpi";
    }

    @RequireRole(UserRole.ADMIN)
    @GetMapping("/admin/staff-kpi/export.xlsx")
    public void export(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       HttpServletResponse response) throws IOException {
        LocalDate today = LocalDate.now();
        var report = staffKpiService.report(startOf(from, today), endOf(to, today));
        try (var workbook = StaffKpiExcel.build(report)) {
            ExcelSupport.writeXlsx(response, "員工KPI_" + report.from() + "_" + report.to() + ".xlsx", workbook);
        }
    }

    @RequireRole({UserRole.ADMIN, UserRole.STAFF})
    @GetMapping("/admin/performance/my-kpi")
    public String mine(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       Model model, @CurrentUser User user) {
        LocalDate today = LocalDate.now();
        model.addAttribute("user", user);
        model.addAttribute("today", today);
        model.addAttribute("report", staffKpiService.mine(user, startOf(from, today), endOf(to, today)));
        return "admin/performance-my-kpi";
    }

    private static LocalDate startOf(LocalDate from, LocalDate today) {
        return from != null ? from : today.withDayOfMonth(1);
    }

    private static LocalDate endOf(LocalDate to, LocalDate today) {
        return to != null ? to : today;
    }
}
