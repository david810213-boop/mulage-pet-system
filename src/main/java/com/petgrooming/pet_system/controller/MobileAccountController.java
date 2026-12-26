package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.ChangePasswordRequest;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.LineBindService;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 員工手機版：帳號設定。
 *
 * 修改密碼、設定 PIN 碼、綁定 LINE（收新預約／低庫存通知用），跟網頁版
 * AccountMvcController 呼叫同樣的 service。表單的 CSRF token 直接從這次請求的 JWT 取出放進隱藏欄位。
 */
@Controller
@RequestMapping("/m/account")
@RequireRole({ UserRole.ADMIN, UserRole.STAFF })
@RequiredArgsConstructor
public class MobileAccountController {

    /** 綁定專用的 LIFF App 網址，跟網頁版綁定頁同一個（application.yml 的 line.liff.bind-url） */
    @Value("${line.liff.bind-url}")
    private String bindLiffUrl;

    private final UserService userService;
    private final LineBindService lineBindService;
    private final OperationLogService operationLogService;
    private final LoginSessionWriter loginSessionWriter;

    @GetMapping({ "", "/" })
    public String account(HttpServletRequest request, Model model, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        model.addAttribute("user", user);
        model.addAttribute("csrf", request.getAttribute("tokenCsrf"));
        model.addAttribute("hasPin", user.getSwitchPin() != null);
        model.addAttribute("lineBound", user.staffNotifyLineId() != null);
        model.addAttribute("bindUrl", bindLiffUrl);
        model.addAttribute("activeTab", "more");
        return "m/account";
    }

    @PostMapping("/password")
    public String changePassword(RedirectAttributes ra,
            HttpServletResponse response,
            @RequestParam String oldPassword,
            @RequestParam String newPassword,
            @RequestParam String confirmPassword,
            @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        if (!newPassword.equals(confirmPassword)) {
            ra.addFlashAttribute("toastError", "兩次輸入的新密碼不一致");
            ra.addFlashAttribute("openSheet", "sheetPwd");
            return "redirect:/m/account";
        }
        try {
            ChangePasswordRequest req = new ChangePasswordRequest();
            req.setOldPassword(oldPassword);
            req.setNewPassword(newPassword);
            userService.changePassword(user.getUsername(), req);
            // 改密碼會讓所有已發出的憑證失效，這台裝置換一個新的，不用重新登入
            loginSessionWriter.start(response, userService.getUserEntityByUsername(user.getUsername()));
            operationLogService.log(user, "AUTH", "CHANGE_PASSWORD", user.getUsername(), "手機版");
            ra.addFlashAttribute("toast", "密碼已修改，下次登入請用新密碼");
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("toastError", e.getMessage());
            ra.addFlashAttribute("openSheet", "sheetPwd");
        }
        return "redirect:/m/account";
    }

    @PostMapping("/pin")
    public String setPin(RedirectAttributes ra,
            @RequestParam String currentPassword,
            @RequestParam String pin,
            @RequestParam String confirmPin,
            @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        if (!pin.equals(confirmPin)) {
            ra.addFlashAttribute("toastError", "兩次輸入的 PIN 碼不一致");
            ra.addFlashAttribute("openSheet", "sheetPin");
            return "redirect:/m/account";
        }
        try {
            userService.setSwitchPin(user.getUsername(), currentPassword, pin);
            operationLogService.log(user, "AUTH", "SET_SWITCH_PIN", user.getUsername(), "手機版");
            ra.addFlashAttribute("toast", "PIN 碼已設定，之後可以用它快速切換身份");
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("toastError", e.getMessage());
            ra.addFlashAttribute("openSheet", "sheetPin");
        }
        return "redirect:/m/account";
    }

    @PostMapping("/bind-line")
    public String bindLine(RedirectAttributes ra, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        ra.addFlashAttribute("bindCode", lineBindService.generateCode(user.getUsername()));
        return "redirect:/m/account";
    }
}
