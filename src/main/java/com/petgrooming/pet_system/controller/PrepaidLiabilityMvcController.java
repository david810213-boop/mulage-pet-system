package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.export.ExcelSupport;
import com.petgrooming.pet_system.export.PrepaidLiabilityExcel;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.PrepaidLiabilityService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.io.IOException;

/** 預收款餘額報表（儲值與訂金的未消費總額）。 */
@Controller
@RequestMapping("/admin/prepaid-report")
@RequiredArgsConstructor
@RequireRole({UserRole.ADMIN})
public class PrepaidLiabilityMvcController {

    private final PrepaidLiabilityService prepaidLiabilityService;

    @GetMapping
    public String page(Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        model.addAttribute("report", prepaidLiabilityService.build());
        return "admin/prepaid-report";
    }

    @GetMapping("/export.xlsx")
    public void exportExcel(HttpServletResponse response) throws IOException {
        var report = prepaidLiabilityService.build();
        try (var workbook = PrepaidLiabilityExcel.build(report)) {
            ExcelSupport.writeXlsx(response, "預收款餘額_" + report.generatedAt().toLocalDate() + ".xlsx", workbook);
        }
    }
}
