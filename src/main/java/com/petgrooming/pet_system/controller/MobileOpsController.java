package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.MobilePendingOperatorGroupView;
import com.petgrooming.pet_system.dto.TopUpRequestResponse;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.AppointmentItemService;
import com.petgrooming.pet_system.service.MobileViewHelper;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.PendingOperatorMatrixService;
import com.petgrooming.pet_system.service.SecondOperatorService;
import com.petgrooming.pet_system.service.BookingDepositService;
import com.petgrooming.pet_system.service.TopUpService;
import com.petgrooming.pet_system.service.WalkInOrderOperatorService;
import lombok.RequiredArgsConstructor;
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
import org.springframework.format.annotation.DateTimeFormat;
import java.util.ArrayList;
import java.util.List;

/**
 * 員工手機版：待補經手人、儲值審核。
 *
 * 待補經手人：預約單跟現場單合在同一頁，一張單一張卡片、一個項目一列選經手人，
 * 按一次「儲存」全部寫入（跟網頁版矩陣表單的「統一儲存」同樣概念），
 * 分別呼叫既有的 AppointmentItemService.fillItemOperator() / WalkInOrderOperatorService.fillOperator()。
 *
 * 儲值審核：顧客在 LINE 送出的轉帳儲值申請，確認入帳或駁回，
 * 呼叫既有的 TopUpService.confirm() / reject()。店家手動加值仍在網頁版（有 CSRF 保護）。
 */
@Controller
@RequestMapping("/m")
@RequireRole({ UserRole.ADMIN, UserRole.STAFF })
@RequiredArgsConstructor
public class MobileOpsController {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("M/d");
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("M/d HH:mm");

    private final PendingOperatorMatrixService pendingOperatorMatrixService;
    private final AppointmentItemService appointmentItemService;
    private final WalkInOrderOperatorService walkInOrderOperatorService;
    private final TopUpService topUpService;
    private final BookingDepositService bookingDepositService;
    private final OperationLogService operationLogService;
    private final SecondOperatorService secondOperatorService;
    private final MobileViewHelper view;

    // ── 待補經手人 ──────────────────────────────────────────────────────
    @GetMapping("/operators")
    public String operators(Model model, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        List<MobilePendingOperatorGroupView> groups = pendingOperatorMatrixService.buildMobileGroups();
        model.addAttribute("user", user);
        model.addAttribute("groups", groups);
        model.addAttribute("lineCount", groups.stream().mapToInt(g -> g.getLines().size()).sum());
        model.addAttribute("dateFmt", DATE_FMT);
        model.addAttribute("staffOptions", view.staffOptions());
        model.addAttribute("secondCandidates", secondOperatorService.candidates(LocalDate.now()));
        model.addAttribute("secondDays", SecondOperatorService.CANDIDATE_DAYS);
        model.addAttribute("activeTab", "more");
        return "m/operators";
    }

    // kinds、itemIds、staffIds 三個平行陣列，一個項目一組；staffId 空白就跳過（維持待補）
    @PostMapping("/operators")
    public String saveOperators(RedirectAttributes ra,
            @RequestParam(required = false) List<String> kinds,
            @RequestParam(required = false) List<Long> itemIds,
            @RequestParam(required = false) List<String> staffIds,
            @RequestParam(required = false) List<String> staffIds2,
            @CurrentUser User user) { // 第二經手人
        if (user == null) {
            return "redirect:/auth/login";
        }
        if (kinds == null || itemIds == null || staffIds == null
                || kinds.size() != itemIds.size() || itemIds.size() != staffIds.size()) {
            ra.addFlashAttribute("toastError", "資料不完整，請重新整理後再試一次");
            return "redirect:/m/operators";
        }
        int filled = 0;
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < itemIds.size(); i++) {
            String staffIdStr = staffIds.get(i);
            if (staffIdStr == null || staffIdStr.isBlank()) {
                continue;
            }
            Long itemId = itemIds.get(i);
            Long staffId = Long.valueOf(staffIdStr);
            String s2 = staffIds2 != null && i < staffIds2.size() ? staffIds2.get(i) : null;
            Long staffId2 = s2 != null && !s2.isBlank() ? Long.valueOf(s2) : null;
            try {
                if ("A".equals(kinds.get(i))) {
                    appointmentItemService.fillItemOperator(itemId, staffId, staffId2);
                    operationLogService.log(user, "APPOINTMENT", "FILL_OPERATOR",
                            "項目 #" + itemId, "指定經手人 #" + staffId + "（手機版）");
                } else {
                    walkInOrderOperatorService.fillOperator(itemId, staffId, staffId2);
                    operationLogService.log(user, "WALKIN", "FILL_OPERATOR",
                            "項目 #" + itemId, "指定經手人 #" + staffId + "（手機版）");
                }
                filled++;
            } catch (IllegalArgumentException | IllegalStateException e) {
                errors.add("項目 #" + itemId + "：" + e.getMessage());
            }
        }
        if (!errors.isEmpty()) {
            ra.addFlashAttribute("toastError", "有 " + errors.size() + " 筆沒存成功（" + errors.get(0) + "）");
        } else if (filled > 0) {
            ra.addFlashAttribute("toast", "已補填 " + filled + " 筆經手人");
        } else {
            ra.addFlashAttribute("toastError", "還沒選任何經手人");
        }
        return "redirect:/m/operators";
    }

    // 事後補第二經手人：一次補一個項目，積分已入帳的會把第一位的積分對半分過去
    @PostMapping("/operators/second")
    public String addSecondOperator(RedirectAttributes ra,
            @RequestParam String kind,
            @RequestParam Long itemId,
            @RequestParam(required = false) Long staffId2,
            @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        try {
            boolean appointment = "A".equals(kind);
            String name = appointment
                    ? secondOperatorService.addToAppointmentItem(itemId, staffId2)
                    : secondOperatorService.addToWalkInItem(itemId, staffId2);
            operationLogService.log(user, appointment ? "APPOINTMENT" : "WALKIN", "FILL_OPERATOR2",
                    "項目 #" + itemId, "補第二經手人 " + name + "（手機版）");
            ra.addFlashAttribute("toast", "已補第二經手人：" + name + "，兩人積分各半");
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("toastError", "沒有補成功：" + e.getMessage());
        }
        return "redirect:/m/operators";
    }

    // ── 儲值審核 ────────────────────────────────────────────────────────
    @GetMapping("/topups")
    public String topups(Model model, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        List<TopUpRequestResponse> pending = topUpService.pending();
        model.addAttribute("user", user);
        model.addAttribute("requests", pending);
        model.addAttribute("totalAmount", pending.stream()
                .mapToInt(r -> r.getAmount() == null ? 0 : r.getAmount()).sum());
        model.addAttribute("dateTimeFmt", DATE_TIME_FMT);
        model.addAttribute("activeTab", "more");
        return "m/topups";
    }

    @PostMapping("/topups/{id}/confirm")
    public String confirmTopup(@PathVariable Long id, RedirectAttributes ra, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        try {
            var result = topUpService.confirm(id, user.getName());
            operationLogService.log(user, "WALLET", "TOPUP_CONFIRM",
                    "會員 " + result.getName(), "+$" + result.getAmount() + "（手機版）");
            ra.addFlashAttribute("toast", "已入帳：" + result.getName() + " +" + result.getAmount());
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("toastError", "確認失敗：" + e.getMessage());
        }
        return "redirect:/m/topups";
    }

    @PostMapping("/topups/{id}/reject")
    public String rejectTopup(@PathVariable Long id, @RequestParam(required = false) String reason, RedirectAttributes ra, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        String r = reason == null ? null : reason.trim();
        try {
            topUpService.reject(id, user.getName(), r == null || r.isEmpty() ? null : r);
            operationLogService.log(user, "WALLET", "TOPUP_REJECT", "儲值申請 #" + id,
                    (r == null ? "" : r) + "（手機版）");
            ra.addFlashAttribute("toast", "已駁回這筆申請");
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("toastError", "駁回失敗：" + e.getMessage());
        }
        return "redirect:/m/topups";
    }

    // ── 訂金核帳（預約訂金目前人工核帳）──────────────────────────────────
    @GetMapping("/deposits")
    public String deposits(Model model, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        model.addAttribute("user", user);
        model.addAttribute("payments", bookingDepositService.pendingPayments());
        model.addAttribute("awaiting", bookingDepositService.awaitingAppointments());
        model.addAttribute("refunds", bookingDepositService.pendingRefunds());
        model.addAttribute("dateFmt", DATE_FMT);
        model.addAttribute("dateTimeFmt", DATE_TIME_FMT);
        model.addAttribute("activeTab", "more");
        return "m/deposits";
    }

    @PostMapping("/deposits/{id}/confirm")
    public String confirmDeposit(@PathVariable Long id, RedirectAttributes ra, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        try {
            var result = bookingDepositService.confirmPayment(id, user.getName());
            operationLogService.log(user, "APPOINTMENT", "DEPOSIT_CONFIRM",
                    "訂金匯款 #" + id, result.customerName() + " " + result.date() + " +$" + result.amount() + "（手機版）");
            ra.addFlashAttribute("toast", result.outstandingNow() == 0
                    ? "已入帳，" + result.customerName() + " 當天的預約已確認"
                    : "已入帳，但當天還差 NT$ " + result.outstandingNow());
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("toastError", "確認失敗：" + e.getMessage());
        }
        return "redirect:/m/deposits";
    }

    @PostMapping("/deposits/{id}/reject")
    public String rejectDeposit(@PathVariable Long id, @RequestParam(required = false) String reason,
            RedirectAttributes ra, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        try {
            bookingDepositService.rejectPayment(id, user.getName(), reason);
            operationLogService.log(user, "APPOINTMENT", "DEPOSIT_REJECT", "訂金匯款 #" + id,
                    (reason == null ? "" : reason.trim()) + "（手機版）");
            ra.addFlashAttribute("toast", "已駁回，系統已通知顧客");
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("toastError", "駁回失敗：" + e.getMessage());
        }
        return "redirect:/m/deposits";
    }

    // 顧客沒在 LINE 回報匯款（私訊、電話告知後五碼），店員對過帳後手動登記並直接入帳
    @PostMapping("/deposits/record")
    public String recordDeposit(@RequestParam Long userId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam String lastFiveDigits, @RequestParam(required = false) String note,
            RedirectAttributes ra, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        try {
            var result = bookingDepositService.recordAndConfirm(userId, date, lastFiveDigits, note, user.getName());
            operationLogService.log(user, "APPOINTMENT", "DEPOSIT_MANUAL_CONFIRM", "訂金匯款 #" + result.id(),
                    result.customerName() + " " + date + " 後五碼 " + result.lastFiveDigits()
                            + " +$" + result.amount() + "（手機版）");
            ra.addFlashAttribute("toast", result.outstandingNow() == 0
                    ? "已入帳，" + result.customerName() + " 當天的預約已確認"
                    : "已入帳，但當天還差 NT$ " + result.outstandingNow());
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("toastError", "入帳失敗：" + e.getMessage());
        }
        return "redirect:/m/deposits";
    }

    // 免收訂金：同一會員同一天的預約都不收，必須填原因（記入操作紀錄）
    @PostMapping("/deposits/waive")
    public String waiveDeposit(@RequestParam Long userId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String reason, RedirectAttributes ra, @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        if (reason == null || reason.isBlank()) {
            ra.addFlashAttribute("toastError", "請填寫免收訂金的原因");
            return "redirect:/m/deposits";
        }
        try {
            int confirmed = bookingDepositService.waive(userId, date);
            operationLogService.log(user, "APPOINTMENT", "DEPOSIT_WAIVE", "會員 #" + userId + " " + date,
                    reason.trim() + "（手機版）");
            ra.addFlashAttribute("toast", "已免收訂金，" + confirmed + " 筆預約已確認");
        } catch (IllegalArgumentException | IllegalStateException e) {
            ra.addFlashAttribute("toastError", "操作失敗：" + e.getMessage());
        }
        return "redirect:/m/deposits";
    }
}
