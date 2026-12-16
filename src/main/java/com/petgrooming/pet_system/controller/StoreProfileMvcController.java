package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.StoreProfileRequest;
import com.petgrooming.pet_system.enums.LiffPage;
import com.petgrooming.pet_system.enums.StoreImageKind;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.StoreProfileService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 後台「店家設定」：店名、聯絡方式、營業時間、LINE 與品牌外觀，只有管理員能看與修改。 */
@Controller
@RequestMapping("/admin/store-profile")
@RequiredArgsConstructor
public class StoreProfileMvcController {

    private static final String PAGE = "redirect:/admin/store-profile";
    private static final String VIEW = "admin/store-profile";

    private final StoreProfileService storeProfileService;
    private final OperationLogService operationLogService;

    @RequireRole(UserRole.ADMIN)
    @GetMapping
    public String page(Model model, @CurrentUser User user) {
        return render(model, user, storeProfileService.form());
    }

    /** 內容有誤時直接重新顯示同一頁，保留剛才填的內容。 */
    @RequireRole(UserRole.ADMIN)
    @PostMapping
    public String save(@Valid @ModelAttribute("form") StoreProfileRequest form, BindingResult bindingResult,
                       Model model, RedirectAttributes ra, @CurrentUser User user) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("errorMsg", firstError(bindingResult));
            return render(model, user, form);
        }
        try {
            List<String> changes = storeProfileService.update(form, user.getUsername());
            for (String change : changes) {
                operationLogService.log(user, "SETTING", "UPDATE_STORE_PROFILE", "店家設定", change);
            }
            ra.addFlashAttribute("successMsg", changes.isEmpty() ? "設定沒有變動" : "已儲存店家設定");
            return PAGE;
        } catch (IllegalArgumentException e) {
            model.addAttribute("errorMsg", e.getMessage());
            return render(model, user, form);
        }
    }

    @RequireRole(UserRole.ADMIN)
    @PostMapping("/images")
    public String uploadImage(@RequestParam StoreImageKind kind, @RequestParam MultipartFile file,
                              RedirectAttributes ra, @CurrentUser User user) {
        try {
            storeProfileService.changeImage(kind, file, user.getUsername());
            operationLogService.log(user, "SETTING", "UPDATE_STORE_IMAGE", "店家設定", "更換" + kind.getLabel());
            ra.addFlashAttribute("successMsg", "已更換" + kind.getLabel());
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMsg", e.getMessage());
        }
        return PAGE;
    }

    private String render(Model model, User user, StoreProfileRequest form) {
        model.addAttribute("user", user);
        model.addAttribute("form", form);
        model.addAttribute("store", storeProfileService.current());
        model.addAttribute("liffPages", LiffPage.values());
        return VIEW;
    }

    /** 時間或數字格式錯誤時 Spring 的訊息是英文的型別說明，不顯示給使用者看。 */
    private static String firstError(BindingResult bindingResult) {
        return bindingResult.getFieldErrors().stream()
                .filter(e -> !e.isBindingFailure())
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .findFirst().orElse("時間或數字格式不正確，請重新填寫");
    }
}
