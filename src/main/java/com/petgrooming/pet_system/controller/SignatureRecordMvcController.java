package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.SignatureRecord;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.SignatureRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** 簽名留存查詢（只能看，不能改）。 */
@Controller
@RequestMapping("/admin/signature-records")
@RequiredArgsConstructor
@RequireRole({UserRole.ADMIN})
public class SignatureRecordMvcController {

    // 每筆都帶簽名圖片，一頁不要放太多
    private static final int PAGE_SIZE = 20;

    private final SignatureRecordService signatureRecordService;

    @GetMapping
    public String list(@RequestParam(defaultValue = SignatureRecord.ORDER_APPOINTMENT) String orderType,
                       @RequestParam(required = false) Long orderId,
                       @RequestParam(defaultValue = "1") int page, Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        model.addAttribute("orderType", orderType);
        model.addAttribute("orderId", orderId);
        if (orderId != null) {
            model.addAttribute("records", signatureRecordService.findByOrder(orderType, orderId));
            model.addAttribute("page", 1);
            model.addAttribute("totalPages", 1);
        } else {
            var result = signatureRecordService.getPage(page - 1, PAGE_SIZE);
            model.addAttribute("records", result.getContent());
            model.addAttribute("page", result.getNumber() + 1);
            model.addAttribute("totalPages", Math.max(result.getTotalPages(), 1));
        }
        return "admin/signature-records";
    }
}
