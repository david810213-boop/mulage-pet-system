package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.export.ExcelSupport;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.StoreDataExportService;
import com.petgrooming.pet_system.service.UserService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.IOException;
import java.time.LocalDate;

/** 全店資料匯出。一次帶走所有顧客個資，所以要再輸入一次密碼，並留下操作紀錄。 */
@Controller
@RequestMapping("/admin/data-export")
@RequiredArgsConstructor
@RequireRole({UserRole.ADMIN})
public class StoreDataExportMvcController {

    private final StoreDataExportService storeDataExportService;
    private final UserService userService;
    private final OperationLogService operationLogService;

    @GetMapping
    public String page(Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        return "admin/data-export";
    }

    /** 回傳 null 代表檔案已經直接寫進回應；密碼錯誤時回到原頁顯示原因。 */
    @PostMapping
    public String download(@RequestParam String password, HttpServletResponse response, Model model,
                           @CurrentUser User user) throws IOException {
        String error = passwordError(user, password);
        if (error != null) {
            model.addAttribute("user", user);
            model.addAttribute("errorMsg", error);
            return "admin/data-export";
        }
        operationLogService.log(user, "SETTING", "EXPORT_ALL_DATA", "全店資料匯出", null);
        ExcelSupport.setAttachment(response, "application/zip", "全店資料_" + LocalDate.now() + ".zip");
        response.setHeader("Cache-Control", "no-store");
        storeDataExportService.writeZip(response.getOutputStream());
        return null;
    }

    private String passwordError(User user, String password) {
        try {
            return userService.authenticate(user.getUsername(), password).isPresent() ? null : "密碼不正確，沒有匯出";
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }
}
