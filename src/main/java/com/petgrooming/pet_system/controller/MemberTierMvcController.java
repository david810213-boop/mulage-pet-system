package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.MemberTierService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** 後台「會員卡設定」頁，儲存走 {@link MemberTierController}。 */
@Controller
@RequestMapping("/admin/member-tiers")
@RequiredArgsConstructor
public class MemberTierMvcController {

    private final MemberTierService memberTierService;

    @RequireRole(UserRole.ADMIN)
    @GetMapping
    public String page(Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        model.addAttribute("tiers", memberTierService.listWithHolders());
        model.addAttribute("minTopUp", memberTierService.minTopUp());
        return "admin/member-tiers";
    }
}
