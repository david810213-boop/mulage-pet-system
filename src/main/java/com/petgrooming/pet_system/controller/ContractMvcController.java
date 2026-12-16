package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.ContractService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** 後台「契約設定」頁，預覽與儲存走 {@link ContractController}。 */
@Controller
@RequestMapping("/admin/contract")
@RequiredArgsConstructor
public class ContractMvcController {

    private final ContractService contractService;

    @RequireRole(UserRole.ADMIN)
    @GetMapping
    public String page(Model model, HttpServletRequest request, @CurrentUser User user) {
        model.addAttribute("user", user);
        // 正式站一律是 https，代理後面的應用程式自己看到的是 http
        model.addAttribute("form", contractService.form("https://" + request.getServerName()));
        model.addAttribute("versions", contractService.listVersions());
        return "admin/contract";
    }
}
