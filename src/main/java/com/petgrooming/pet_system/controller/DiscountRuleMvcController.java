package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.DiscountScope;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.DiscountRuleService;
import com.petgrooming.pet_system.service.TailRoundingService;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** 後台「優惠規則」頁，儲存走 {@link DiscountRuleController}。 */
@Controller
@RequestMapping("/admin/discount-rules")
@RequiredArgsConstructor
public class DiscountRuleMvcController {

    private final DiscountRuleService discountRuleService;
    private final TailRoundingService tailRoundingService;

    @RequireRole(UserRole.ADMIN)
    @GetMapping
    public String page(Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        model.addAttribute("rules", discountRuleService.listAll());
        model.addAttribute("scopes", DiscountScope.values());
        model.addAttribute("comboChoices", discountRuleService.comboChoices());
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("tailRoundingEnabled", tailRoundingService.isEnabled());
        return "admin/discount-rules";
    }
}
