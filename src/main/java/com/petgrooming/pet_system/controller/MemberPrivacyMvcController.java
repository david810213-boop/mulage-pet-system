package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.MemberPrivacyService;
import com.petgrooming.pet_system.service.OperationLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 會員匿名化（顧客依個資法要求刪除資料），只有管理員能操作。 */
@Controller
@RequestMapping("/admin/customers/{username}/anonymize")
@RequiredArgsConstructor
@RequireRole({UserRole.ADMIN})
public class MemberPrivacyMvcController {

    private static final String LIST_PAGE = "redirect:/admin/customers";

    private final MemberPrivacyService memberPrivacyService;
    private final OperationLogService operationLogService;

    @GetMapping
    public String confirmPage(@PathVariable String username, Model model, RedirectAttributes ra,
                              @CurrentUser User user) {
        try {
            model.addAttribute("preview", memberPrivacyService.preview(username));
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
            return LIST_PAGE;
        }
        model.addAttribute("user", user);
        return "admin/member-anonymize";
    }

    @PostMapping
    public String anonymize(@PathVariable String username, @RequestParam String confirmName,
                            @RequestParam boolean keepSignatures, RedirectAttributes ra, @CurrentUser User user) {
        try {
            String name = memberPrivacyService.preview(username).name();
            if (!name.trim().equals(confirmName.trim())) {
                ra.addFlashAttribute("errorMsg", "輸入的姓名跟會員姓名不一致，沒有執行");
                ra.addAttribute("username", username);
                return "redirect:/admin/customers/{username}/anonymize";
            }
            MemberPrivacyService.ExternalCopies copies = memberPrivacyService.anonymize(username, keepSignatures);
            int failed = memberPrivacyService.deleteExternalCopies(copies);
            operationLogService.log(user, "CUSTOMER", "ANONYMIZE_MEMBER", "會員 " + copies.newUsername(),
                    (keepSignatures ? "保留簽名圖片" : "簽名圖片已刪除")
                            + (failed > 0 ? "；" + failed + " 個雲端照片或日曆事件刪除失敗" : ""));
            ra.addFlashAttribute("successMsg", "已匿名化，這位會員的代號是 " + copies.newUsername());
            if (failed > 0) {
                ra.addFlashAttribute("errorMsg", "有 " + failed
                        + " 個雲端照片或 Google 日曆事件沒有刪除成功，請到 Cloudinary／Google 日曆手動確認");
            }
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return LIST_PAGE;
    }
}
