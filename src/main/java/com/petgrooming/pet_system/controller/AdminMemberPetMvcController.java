package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.PetRequest;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.PetService;
import com.petgrooming.pet_system.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 店家幫會員新增毛孩：顧客不方便自己在 LINE 填寫（長輩、現場報到）時，由員工在會員信息頁代填。
 * 表單沿用 pets/form.html，毛孩記在該會員名下。
 */
@Controller
@RequestMapping("/admin/customers/{username}/pets")
@RequiredArgsConstructor
@RequireRole({UserRole.ADMIN, UserRole.STAFF})
public class AdminMemberPetMvcController {

    private final PetService petService;
    private final UserService userService;
    private final OperationLogService operationLogService;

    @GetMapping("/new")
    public String newForm(@PathVariable String username, Model model, RedirectAttributes ra,
                          @CurrentUser User staff) {
        User member = memberOrNull(username);
        if (member == null) {
            ra.addFlashAttribute("errorMsg", "找不到這位會員");
            return "redirect:/admin/customers";
        }
        PetRequest req = new PetRequest();
        req.setOwnerPhone(member.getPhone());
        prepareForm(model, member, req);
        model.addAttribute("user", staff);
        return "pets/form";
    }

    @PostMapping
    public String create(@PathVariable String username,
                         @Valid @ModelAttribute("petRequest") PetRequest req,
                         BindingResult bindingResult,
                         @RequestParam(name = "coatType", required = false) CoatType coatType,
                         Model model, RedirectAttributes ra,
                         @CurrentUser User staff) {
        User member = memberOrNull(username);
        if (member == null) {
            ra.addFlashAttribute("errorMsg", "找不到這位會員");
            return "redirect:/admin/customers";
        }
        if (bindingResult.hasErrors()) {
            prepareForm(model, member, req);
            model.addAttribute("user", staff);
            model.addAttribute("errorMsg", bindingResult.getAllErrors().get(0).getDefaultMessage());
            return "pets/form";
        }
        try {
            var created = petService.addPet(member.getUsername(), req);
            if (coatType != null && created.getId() != null) {
                petService.setCoatType(created.getId(), coatType);
            }
            operationLogService.log(staff, "CUSTOMER", "ADD_PET",
                    "幫會員 " + member.getName() + " 新增寵物 " + created.getName() + " #" + created.getId(),
                    req.getBreed());
            ra.addFlashAttribute("successMsg", "已幫 " + member.getName() + " 新增毛孩「" + created.getName()
                    + "」，可以在下方幫牠上傳照片");
            return "redirect:/admin/customers/" + URLEncoder.encode(member.getUsername(), StandardCharsets.UTF_8)
                    + "#tab-pets";
        } catch (IllegalArgumentException e) {
            prepareForm(model, member, req);
            model.addAttribute("user", staff);
            model.addAttribute("errorMsg", e.getMessage());
            return "pets/form";
        }
    }

    private User memberOrNull(String username) {
        return userService.findByUsername(username)
                .filter(u -> u.getRole() == UserRole.CUSTOMER)
                .orElse(null);
    }

    private static void prepareForm(Model model, User member, PetRequest req) {
        String detailUrl = "/admin/customers/" + URLEncoder.encode(member.getUsername(), StandardCharsets.UTF_8);
        model.addAttribute("petRequest", req);
        model.addAttribute("petTypes", PetType.values());
        model.addAttribute("coatTypes", CoatType.values());
        model.addAttribute("formAction", detailUrl + "/pets");
        model.addAttribute("cancelUrl", detailUrl + "#tab-pets");
        model.addAttribute("ownerName", member.getName());
    }
}
