package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.BookingPolicyRequest;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.BookingPolicyService;
import com.petgrooming.pet_system.service.OperationLogService;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 後台「預約與訂金規則」，只有管理員能看與修改。 */
@Controller
@RequestMapping("/admin/booking-policy")
@RequiredArgsConstructor
public class BookingPolicyMvcController {

    private final BookingPolicyService bookingPolicyService;
    private final OperationLogService operationLogService;

    @RequireRole(UserRole.ADMIN)
    @GetMapping
    public String page(Model model, @CurrentUser User user) {
        return render(model, user, BookingPolicyRequest.from(bookingPolicyService.current()));
    }

    /** 內容有誤時直接重新顯示同一頁，保留剛才填的內容。 */
    @RequireRole(UserRole.ADMIN)
    @PostMapping
    public String save(@Valid @ModelAttribute("form") BookingPolicyRequest form, BindingResult bindingResult,
                       Model model, RedirectAttributes ra, @CurrentUser User user) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("errorMsg", firstError(bindingResult));
            return render(model, user, form);
        }
        try {
            List<String> changes = bookingPolicyService.update(form, user.getUsername());
            for (String change : changes) {
                operationLogService.log(user, "SETTING", "UPDATE_BOOKING_POLICY", "預約與訂金規則", change);
            }
            ra.addFlashAttribute("successMsg", changes.isEmpty() ? "設定沒有變動" : "已儲存預約與訂金規則");
            return "redirect:/admin/booking-policy";
        } catch (IllegalArgumentException e) {
            model.addAttribute("errorMsg", e.getMessage());
            return render(model, user, form);
        }
    }

    private String render(Model model, User user, BookingPolicyRequest form) {
        model.addAttribute("user", user);
        model.addAttribute("form", form);
        model.addAttribute("rules", bookingPolicyService.text());
        return "admin/booking-policy";
    }

    /** 數字格式錯誤時 Spring 的訊息是英文的型別說明，不顯示給使用者看。 */
    private static String firstError(BindingResult bindingResult) {
        return bindingResult.getFieldErrors().stream()
                .filter(e -> !e.isBindingFailure())
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .findFirst().orElse("數字格式不正確，請重新填寫");
    }
}
