package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.exception.MemberException;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.SwitchUserService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 共用平板（例如店內 iPad）快速切換使用者。
 *
 * 安全設計重點：
 * - 這條路徑本身要求「目前裝置已經是某個店家/員工帳號登入狀態」才能使用
 *   （不是給完全未登入的人快速登入用的後門，只是「已登入的裝置」換人操作時的捷徑）。
 * - 每個員工要自己先在「帳號設定 → 設定 PIN 碼」設定過 4 位數 PIN，才會出現在切換清單裡，
 *   沒設定過 PIN 的人沒辦法被切換過去。
 * - 切換當下一樣要輸入該目標帳號自己的 PIN 碼，不是輸入目前登入者的 PIN，
 *   避免「隨便點一個人的名字就直接變成他」。
 */
@Controller
@RequestMapping("/auth/switch-user")
@RequiredArgsConstructor
public class SwitchUserController {

    private final SwitchUserService switchUserService;
    private final OperationLogService operationLogService;
    private final LoginSessionWriter loginSessionWriter;

    // ── GET /auth/switch-user ─────────────────────────────────────────────
    // 列出所有「已設定 PIN 碼」的正職員工與管理員，供點選切換
    @GetMapping
    public String switchUserPage(Model model, @CurrentUser User currentUser) {
        if (currentUser == null || currentUser.isCustomer()) {
            return "redirect:/auth/login";
        }

        model.addAttribute("user", currentUser);
        model.addAttribute("switchable", switchUserService.candidates());
        return "auth/switch-user";
    }

    // ── POST /auth/switch-user ────────────────────────────────────────────
    @PostMapping
    public String doSwitch(@RequestParam Long targetUserId,
                           @RequestParam String pin,
                           HttpServletResponse response,
                           RedirectAttributes ra,
                           @CurrentUser User currentUser) {
        if (currentUser == null || currentUser.isCustomer()) {
            return "redirect:/auth/login";
        }

        User target;
        try {
            target = switchUserService.verify(targetUserId, pin);
        } catch (MemberException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
            return "redirect:/auth/switch-user";
        }

        // 驗證通過：換掉目前的登入 Cookie（含重新產生的 CSRF token）
        loginSessionWriter.start(response, target);

        operationLogService.log(currentUser, "AUTH", "SWITCH_USER",
                target.getUsername(), "由 " + currentUser.getUsername() + " 切換身份");

        ra.addFlashAttribute("successMsg", "已切換為 " + target.getName());
        return "redirect:/dashboard";
    }
}
