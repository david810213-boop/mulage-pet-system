package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

// 後台「操作紀錄」頁面：僅 ADMIN 可查看，記錄各項關鍵操作（保留 60 天）
@Controller
@RequestMapping("/admin/operation-logs")
@RequiredArgsConstructor
public class OperationLogMvcController {

    // 操作紀錄只保留 60 天但筆數多，分頁查，不一次載入全部
    private static final int PAGE_SIZE = 50;

    private final OperationLogService operationLogService;

    @RequireRole(UserRole.ADMIN)
    @GetMapping
    public String list(Model model,
                       @RequestParam(required = false) String category,
                       @RequestParam(defaultValue = "1") int page,
                       @CurrentUser User loginUser) {
        model.addAttribute("user", loginUser);
        var logs = operationLogService.getPage(category, page - 1, PAGE_SIZE);
        model.addAttribute("logs", logs.getContent());
        model.addAttribute("page", logs.getNumber() + 1);
        model.addAttribute("totalPages", Math.max(logs.getTotalPages(), 1));
        model.addAttribute("totalCount", logs.getTotalElements());
        model.addAttribute("category", category);
        return "admin/operation-logs";
    }
}
