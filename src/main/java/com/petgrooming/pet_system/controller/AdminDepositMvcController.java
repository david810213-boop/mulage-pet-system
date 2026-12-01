package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.DepositPaymentView;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.BookingDepositService;
import com.petgrooming.pet_system.service.OperationLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** 網頁版訂金核帳：跟手機版 /m/deposits 同一套流程，另外可以手動填後五碼直接入帳。 */
@Controller
@RequestMapping("/admin/deposits")
@RequiredArgsConstructor
@RequireRole({UserRole.ADMIN, UserRole.STAFF})
public class AdminDepositMvcController {

    private static final String BACK = "redirect:/admin/deposits";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("M/d");
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("M/d HH:mm");

    private final BookingDepositService bookingDepositService;
    private final OperationLogService operationLogService;

    @GetMapping
    public String page(Model model, @CurrentUser User user) {
        model.addAttribute("user", user);
        model.addAttribute("payments", bookingDepositService.pendingPayments());
        model.addAttribute("awaiting", bookingDepositService.awaitingAppointments());
        model.addAttribute("refunds", bookingDepositService.pendingRefunds());
        model.addAttribute("dateFmt", DATE_FMT);
        model.addAttribute("dateTimeFmt", DATE_TIME_FMT);
        return "admin/deposits";
    }

    @PostMapping("/{id}/confirm")
    public String confirm(@PathVariable Long id, RedirectAttributes ra, @CurrentUser User user) {
        try {
            DepositPaymentView result = bookingDepositService.confirmPayment(id, user.getName());
            operationLogService.log(user, "APPOINTMENT", "DEPOSIT_CONFIRM", "訂金匯款 #" + id,
                    result.customerName() + " " + result.date() + " +$" + result.amount() + "（網頁版）");
            ra.addFlashAttribute("successMsg", confirmedMessage(result));
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("errorMsg", "確認失敗：" + e.getMessage());
        }
        return BACK;
    }

    @PostMapping("/{id}/reject")
    public String reject(@PathVariable Long id, @RequestParam(required = false) String reason,
                         RedirectAttributes ra, @CurrentUser User user) {
        try {
            bookingDepositService.rejectPayment(id, user.getName(), reason);
            operationLogService.log(user, "APPOINTMENT", "DEPOSIT_REJECT", "訂金匯款 #" + id,
                    (reason == null ? "" : reason.trim()) + "（網頁版）");
            ra.addFlashAttribute("successMsg", "已駁回，系統已通知顧客");
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("errorMsg", "駁回失敗：" + e.getMessage());
        }
        return BACK;
    }

    // 顧客沒在 LINE 回報匯款（私訊、電話告知後五碼），店員對過帳後手動登記並直接入帳
    @PostMapping("/record")
    public String record(@RequestParam Long userId,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                         @RequestParam String lastFiveDigits, @RequestParam(required = false) String note,
                         RedirectAttributes ra, @CurrentUser User user) {
        try {
            DepositPaymentView result = bookingDepositService.recordAndConfirm(
                    userId, date, lastFiveDigits, note, user.getName());
            operationLogService.log(user, "APPOINTMENT", "DEPOSIT_MANUAL_CONFIRM", "訂金匯款 #" + result.id(),
                    result.customerName() + " " + date + " 後五碼 " + result.lastFiveDigits()
                            + " +$" + result.amount() + "（網頁版）");
            ra.addFlashAttribute("successMsg", confirmedMessage(result));
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("errorMsg", "入帳失敗：" + e.getMessage());
        }
        return BACK;
    }

    // 免收訂金：同一會員同一天的預約都不收，必須填原因（記入操作紀錄）
    @PostMapping("/waive")
    public String waive(@RequestParam Long userId,
                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                        @RequestParam(required = false) String reason, RedirectAttributes ra,
                        @CurrentUser User user) {
        if (reason == null || reason.isBlank()) {
            ra.addFlashAttribute("errorMsg", "請填寫免收訂金的原因");
            return BACK;
        }
        try {
            int confirmed = bookingDepositService.waive(userId, date);
            operationLogService.log(user, "APPOINTMENT", "DEPOSIT_WAIVE", "會員 #" + userId + " " + date,
                    reason.trim() + "（網頁版）");
            ra.addFlashAttribute("successMsg", "已免收訂金，" + confirmed + " 筆預約已確認");
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("errorMsg", "操作失敗：" + e.getMessage());
        }
        return BACK;
    }

    @PostMapping("/refunds/{appointmentId}/done")
    public String refunded(@PathVariable Long appointmentId, RedirectAttributes ra, @CurrentUser User user) {
        try {
            bookingDepositService.markRefunded(appointmentId);
            operationLogService.log(user, "APPOINTMENT", "DEPOSIT_REFUNDED", "預約 #" + appointmentId,
                    "已標記訂金退款完成（網頁版）");
            ra.addFlashAttribute("successMsg", "已標記訂金退款完成");
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("errorMsg", "操作失敗：" + e.getMessage());
        }
        return BACK;
    }

    private static String confirmedMessage(DepositPaymentView result) {
        return result.outstandingNow() == 0
                ? "已入帳，" + result.customerName() + " " + result.date().format(DATE_FMT) + " 的預約已確認並通知顧客"
                : "已入帳，但當天還差 NT$ " + result.outstandingNow();
    }
}
