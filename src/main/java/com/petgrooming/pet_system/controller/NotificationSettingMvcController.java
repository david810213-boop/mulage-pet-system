package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.NotificationSettingsRequest;
import com.petgrooming.pet_system.enums.NotificationRecipientMode;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.NotificationSettingService;
import com.petgrooming.pet_system.service.OperationLogService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 後台「LINE 通知設定」：各種通知的開關與收件對象，只有管理員能看與修改。 */
@Controller
@RequestMapping("/admin/notification-settings")
@RequiredArgsConstructor
public class NotificationSettingMvcController {

    private static final String PAGE = "redirect:/admin/notification-settings";

    private final NotificationSettingService notificationSettingService;
    private final OperationLogService operationLogService;

    @RequireRole(UserRole.ADMIN)
    @GetMapping
    public String page(Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        model.addAttribute("settings", notificationSettingService.settings());
        model.addAttribute("audiences", List.of(true, false)); // 先列發給店內的，再列發給顧客的
        model.addAttribute("modes", NotificationRecipientMode.values());
        model.addAttribute("staffOptions", notificationSettingService.staffOptions());
        return "admin/notification-settings";
    }

    @RequireRole(UserRole.ADMIN)
    @PostMapping
    public String save(@Valid @ModelAttribute NotificationSettingsRequest form, BindingResult bindingResult,
                       RedirectAttributes ra, @CurrentUser User user) {
        if (bindingResult.hasErrors()) {
            ra.addFlashAttribute("errorMsg", "設定內容不正確，請重新整理頁面後再試");
            return PAGE;
        }
        try {
            List<String> changes = notificationSettingService.update(form, user.getUsername());
            for (String change : changes) {
                operationLogService.log(user, "SETTING", "UPDATE_NOTIFICATION", "LINE 通知設定", change);
            }
            ra.addFlashAttribute("successMsg", changes.isEmpty() ? "設定沒有變動" : "已儲存 LINE 通知設定");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return PAGE;
    }
}
