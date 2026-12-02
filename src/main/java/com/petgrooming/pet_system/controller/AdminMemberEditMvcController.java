package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.WalletResponse;
import com.petgrooming.pet_system.enums.MemberCardTier;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.UserService;
import com.petgrooming.pet_system.service.WalletService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * 會員信息頁的「管理員修改」：電話、會員卡等級與期限、儲值金加扣。只限管理員，每次修改都寫操作紀錄，
 * 取代之前直接下 SQL 更正資料的做法。
 */
@Controller
@RequestMapping("/admin/customers/{username}")
@RequiredArgsConstructor
@RequireRole({UserRole.ADMIN})
public class AdminMemberEditMvcController {

    private final UserService userService;
    private final WalletService walletService;
    private final OperationLogService operationLogService;

    @PostMapping("/phone")
    public String updatePhone(@PathVariable String username, @RequestParam String phone,
                              RedirectAttributes ra, @CurrentUser User user) {
        try {
            String old = userService.adminUpdatePhone(username, phone);
            String now = userService.getUserEntityByUsername(username).getPhone();
            operationLogService.log(user, "MEMBER", "MEMBER_PHONE_UPDATE", "會員 " + username,
                    (old == null ? "（未填）" : old) + " → " + now);
            ra.addFlashAttribute("successMsg", "電話已改為 " + now);
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("errorMsg", "修改電話失敗：" + e.getMessage());
        }
        return back(username);
    }

    @PostMapping("/card")
    public String updateCard(@PathVariable String username, @RequestParam MemberCardTier tier,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                             LocalDate activatedAt,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                             LocalDate expiresAt,
                             @RequestParam(required = false) String reason,
                             RedirectAttributes ra, @CurrentUser User user) {
        if (reason == null || reason.isBlank()) {
            ra.addFlashAttribute("errorMsg", "請填寫修改會員卡的原因");
            return back(username);
        }
        try {
            WalletResponse before = walletService.getWallet(username);
            WalletResponse after = walletService.updateCard(username, tier, activatedAt, expiresAt);
            operationLogService.log(user, "MEMBER", "MEMBER_CARD_UPDATE", "會員 " + username,
                    describe(before) + " → " + describe(after) + "；原因：" + reason.trim());
            ra.addFlashAttribute("successMsg", "會員卡已改為 " + describe(after));
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("errorMsg", "修改會員卡失敗：" + e.getMessage());
        }
        return back(username);
    }

    @PostMapping("/balance-adjust")
    public String adjustBalance(@PathVariable String username, @RequestParam String direction,
                                @RequestParam int amount, @RequestParam(required = false) String reason,
                                RedirectAttributes ra, @CurrentUser User user) {
        if (amount <= 0) {
            ra.addFlashAttribute("errorMsg", "調整金額請填大於 0 的數字");
            return back(username);
        }
        int signed = "deduct".equals(direction) ? -amount : amount;
        try {
            WalletResponse after = walletService.adjustBalance(username, signed, reason);
            operationLogService.log(user, "MEMBER", "WALLET_ADJUST", "會員 " + username,
                    (signed > 0 ? "+$" : "-$") + amount + "，調整後餘額 $" + after.getBalance()
                            + "；原因：" + reason.trim());
            ra.addFlashAttribute("successMsg", (signed > 0 ? "已加值 $" : "已扣除 $") + amount
                    + "，目前餘額 $" + after.getBalance());
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("errorMsg", "調整儲值金失敗：" + e.getMessage());
        }
        return back(username);
    }

    private static String describe(WalletResponse w) {
        if (w.getCardTier() == MemberCardTier.NONE) return "無會員卡";
        return w.getCardTierLabel() + (w.getCardExpiresAt() == null ? "（無期限）" : "（到期 " + w.getCardExpiresAt() + "）");
    }

    private static String back(String username) {
        return "redirect:/admin/customers/" + UriUtils.encodePathSegment(username, StandardCharsets.UTF_8);
    }
}
