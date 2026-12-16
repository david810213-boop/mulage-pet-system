package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.dto.ChangePasswordRequest;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.LineBindService;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.UserService;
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

// 員工／管理員登入後，自行修改自己的密碼（需先驗證舊密碼）
@Controller
@RequestMapping("/account")
@RequiredArgsConstructor
public class AccountMvcController {

    private final UserService userService;
    private final OperationLogService operationLogService;
    private final LineBindService lineBindService;
    private final LoginSessionWriter loginSessionWriter;

    /** 店員綁定 LINE 用的 LIFF 網址（application.yml 的 line.liff.bind-url） */
    @Value("${line.liff.bind-url}")
    private String bindLiffUrl;

    // ── GET /account/password ──────────────────────────────────────────────
    @GetMapping("/password")
    public String changePasswordPage(Model model, @CurrentUser User user) {
        if (user == null || user.isCustomer()) return "redirect:/dashboard";
        model.addAttribute("user", user);
        return "account/change-password";
    }

    // ── POST /account/password ─────────────────────────────────────────────
    @PostMapping("/password")
    public String changePassword(@RequestParam String oldPassword,
                                 @RequestParam String newPassword,
                                 @RequestParam String confirmPassword,
                                 Model model,
                                 HttpServletResponse response,
                                 RedirectAttributes ra,
                                 @CurrentUser User user) {
        if (user == null || user.isCustomer()) return "redirect:/dashboard";

        boolean replacingInitialPassword = user.isMustChangePassword();
        model.addAttribute("user", user);

        if (!newPassword.equals(confirmPassword)) {
            model.addAttribute("errorMsg", "兩次輸入的新密碼不一致");
            return "account/change-password";
        }

        try {
            ChangePasswordRequest req = new ChangePasswordRequest();
            req.setOldPassword(oldPassword);
            req.setNewPassword(newPassword);
            userService.changePassword(user.getUsername(), req);
            operationLogService.log(user, "AUTH", "CHANGE_PASSWORD", user.getUsername(), null);
            if (replacingInitialPassword) {
                // 目前的 token 標記了「只能改密碼」，換一個正常的，不用重新登入
                loginSessionWriter.start(response, userService.getUserEntityByUsername(user.getUsername()));
                ra.addFlashAttribute("successMsg", "密碼修改成功，可以開始使用系統");
                return "redirect:/dashboard";
            }
            model.addAttribute("successMsg", "密碼修改成功，下次登入請使用新密碼");
        } catch (IllegalArgumentException e) {
            model.addAttribute("errorMsg", e.getMessage());
        }
        return "account/change-password";
    }

    // ── GET /account/pin ──────────────────────────────────────────────────
    // 設定共用平板快速切換使用者用的 PIN 碼
    @GetMapping("/pin")
    public String setPinPage(Model model, @CurrentUser User user) {
        if (user == null || user.isCustomer()) return "redirect:/dashboard";
        model.addAttribute("user", user);
        model.addAttribute("hasPin", user.getSwitchPin() != null);
        return "account/set-pin";
    }

    // ── POST /account/pin ───────────────────────────────────────────────────
    @PostMapping("/pin")
    public String setPin(@RequestParam String currentPassword,
                         @RequestParam String pin,
                         @RequestParam String confirmPin,
                         Model model,
                         @CurrentUser User user) {
        if (user == null || user.isCustomer()) return "redirect:/dashboard";

        model.addAttribute("user", user);
        model.addAttribute("hasPin", user.getSwitchPin() != null);

        if (!pin.equals(confirmPin)) {
            model.addAttribute("errorMsg", "兩次輸入的 PIN 碼不一致");
            return "account/set-pin";
        }

        try {
            userService.setSwitchPin(user.getUsername(), currentPassword, pin);
            operationLogService.log(user, "AUTH", "SET_SWITCH_PIN", user.getUsername(), null);
            model.addAttribute("successMsg", "PIN 碼設定成功，之後可以用它快速切換身份");
            model.addAttribute("hasPin", true);
        } catch (IllegalArgumentException e) {
            model.addAttribute("errorMsg", e.getMessage());
        }
        return "account/set-pin";
    }

    // ── GET /account/bind-line ───────────────────────────────────────────
    // 店員/店家綁定 LINE 帳號（讓低庫存等通知發得到這支手機）
    @GetMapping("/bind-line")
    public String bindLinePage(Model model, @CurrentUser User user) {
        if (user == null || user.isCustomer()) return "redirect:/dashboard";
        model.addAttribute("user", user);
        model.addAttribute("alreadyBound", user.staffNotifyLineId() != null);
        model.addAttribute("bindUrl", bindLiffUrl);
        return "account/bind-line";
    }

    // ── POST /account/bind-line/generate-code ────────────────────────────
    // 產生 6 位數驗證碼，帶去手機的 LIFF 頁面輸入兌換綁定
    @PostMapping("/bind-line/generate-code")
    public String generateBindCode(Model model, @CurrentUser User user) {
        if (user == null || user.isCustomer()) return "redirect:/dashboard";
        model.addAttribute("user", user);
        model.addAttribute("alreadyBound", user.staffNotifyLineId() != null);
        model.addAttribute("bindUrl", bindLiffUrl);

        String code = lineBindService.generateCode(user.getUsername());
        model.addAttribute("bindCode", code);
        return "account/bind-line";
    }

    // ── POST /account/bind-line/unbind ───────────────────────────────────
    // 解除通知用 LINE（換手機、離職時用）；from=m 時回手機版「我的帳號」
    @PostMapping("/bind-line/unbind")
    public String unbindLine(@RequestParam(required = false) String from, @CurrentUser User user,
                             RedirectAttributes ra) {
        if (user == null || user.isCustomer()) return "redirect:/dashboard";
        lineBindService.unbind(user.getUsername());
        operationLogService.log(user, "AUTH", "UNBIND_LINE", user.getUsername(), null);
        ra.addFlashAttribute("successMsg", "已解除 LINE 綁定，之後不會再收到店內通知");
        ra.addFlashAttribute("toast", "已解除 LINE 綁定");
        return "m".equals(from) ? "redirect:/m/account" : "redirect:/account/bind-line";
    }
}
