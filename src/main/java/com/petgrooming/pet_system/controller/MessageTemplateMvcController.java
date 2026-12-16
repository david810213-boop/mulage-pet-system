package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.MessageTemplateService;
import com.petgrooming.pet_system.service.OperationLogService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 後台「通知文案」：修改發給顧客的 LINE 通知文字，只有管理員能看與修改。 */
@Controller
@RequestMapping("/admin/message-templates")
@RequiredArgsConstructor
public class MessageTemplateMvcController {

    private final MessageTemplateService messageTemplateService;
    private final OperationLogService operationLogService;

    /** type 是要先展開的那一則。 */
    @RequireRole(UserRole.ADMIN)
    @GetMapping
    public String page(@RequestParam(required = false) NotificationType type, Model model, @CurrentUser User user) {
        return render(model, user, type, null);
    }

    /** 內容有誤時直接重新顯示同一頁，保留剛才輸入的文字。 */
    @RequireRole(UserRole.ADMIN)
    @PostMapping
    public String save(@RequestParam NotificationType type, @RequestParam String body,
                       Model model, RedirectAttributes ra, @CurrentUser User user) {
        try {
            List<String> changes = messageTemplateService.update(type, body, user.getUsername());
            for (String change : changes) {
                operationLogService.log(user, "SETTING", "UPDATE_MESSAGE_TEMPLATE",
                        "通知文案：" + type.getLabel(), change);
            }
            ra.addFlashAttribute("successMsg",
                    changes.isEmpty() ? "內容沒有變動" : "已儲存「" + type.getLabel() + "」的文案");
            ra.addAttribute("type", type.name());
            return "redirect:/admin/message-templates";
        } catch (IllegalArgumentException e) {
            model.addAttribute("errorMsg", e.getMessage());
            return render(model, user, type, body);
        }
    }

    private String render(Model model, User user, NotificationType openType, String rejectedBody) {
        model.addAttribute("user", user);
        model.addAttribute("templates", messageTemplateService.templates());
        model.addAttribute("openType", openType);
        model.addAttribute("rejectedBody", rejectedBody);
        return "admin/message-templates";
    }
}
