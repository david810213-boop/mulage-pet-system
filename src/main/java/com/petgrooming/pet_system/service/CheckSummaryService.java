package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.CheckSummaryView;
import com.petgrooming.pet_system.dto.WalletResponse;
import com.petgrooming.pet_system.enums.MemberCardTier;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.model.WalkInOrderItem;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.service.discount.CheckoutAmount;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 核對頁的會員等級與金額統計。折扣後金額直接用結帳的預覽計算（PaymentService／WalkInPaymentService），
 * 核對時看到的金額才會跟結帳一致。
 */
@Service
@RequiredArgsConstructor
public class CheckSummaryService {

    private final AppointmentRepository appointmentRepository;
    private final AppointmentItemRepository appointmentItemRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final PaymentService paymentService;
    private final WalkInPaymentService walkInPaymentService;
    private final WalletService walletService;
    private final BookingDepositService bookingDepositService;

    // 預覽會順便替還沒有錢包的會員建立錢包（WalletService.getWallet），所以不能用唯讀交易
    @Transactional
    public Optional<CheckSummaryView> forAppointment(Long appointmentId) {
        Appointment appointment = appointmentRepository.findById(appointmentId).orElse(null);
        if (appointment == null || appointment.getUser() == null) {
            return Optional.empty();
        }
        List<AppointmentItem> items = appointmentItemRepository.findByAppointmentId(appointmentId);
        int total = items.isEmpty()
                ? appointment.getTotalAmount()
                : items.stream().mapToInt(AppointmentItem::getPrice).sum();
        WalletResponse wallet = walletService.getWallet(appointment.getUser().getUsername());
        return Optional.of(build(wallet, total,
                paymentService.previewStandard(appointmentId).amount(),
                paymentService.previewWallet(appointmentId).amount(),
                bookingDepositService.creditFor(appointmentId)));
    }

    @Transactional
    public Optional<CheckSummaryView> forWalkIn(Long orderId) {
        WalkInOrder order = walkInOrderRepository.findById(orderId).orElse(null);
        if (order == null) {
            return Optional.empty();
        }
        int total = order.getItems().stream().mapToInt(WalkInOrderItem::getPrice).sum();
        int standard = walkInPaymentService.previewStandard(orderId).amount();
        User member = order.getMember();
        if (member == null) {
            return Optional.of(new CheckSummaryView("非會員", total, standard, null, 0));
        }
        WalletResponse wallet = walletService.getWallet(member.getUsername());
        Integer walletAmount = walkInPaymentService.previewWallet(orderId).map(CheckoutAmount::amount).orElse(null);
        return Optional.of(build(wallet, total, standard, walletAmount, 0));
    }

    /**
     * 會員折扣只在用儲值金付款時套用，所以有會員折扣時折扣後金額以儲值金付款計算，
     * 另外寫出現金／Line Pay／匯款的金額；沒有會員折扣時兩者相同。
     */
    static CheckSummaryView build(WalletResponse wallet, int total, int standard, Integer walletAmount,
            int depositCredit) {
        boolean memberDiscount = wallet.isCardActive() && wallet.getDiscount() < 1.0
                && walletAmount != null && walletAmount < standard;
        if (memberDiscount) {
            return new CheckSummaryView(tierLabel(wallet), total, walletAmount,
                    "用儲值金付款；現金／Line Pay／匯款為 $" + String.format("%,d", standard), depositCredit);
        }
        return new CheckSummaryView(tierLabel(wallet), total, standard, null, depositCredit);
    }

    static String tierLabel(WalletResponse wallet) {
        if (wallet.getCardTier() == null || wallet.getCardTier() == MemberCardTier.NONE) {
            return "無會員卡";
        }
        String label = wallet.getCardTierLabel();
        if (!wallet.isCardActive()) {
            return label + "（已到期，不適用會員折扣）";
        }
        StringBuilder sb = new StringBuilder(label);
        if (wallet.getDiscount() < 1.0) {
            sb.append("（儲值金付款享 ").append(discountText(wallet.getDiscount())).append(" 折");
            if (wallet.getCardExpiresAt() != null) {
                sb.append("，到期 ").append(wallet.getCardExpiresAt());
            }
            sb.append("）");
        } else if (wallet.getCardExpiresAt() != null) {
            sb.append("（到期 ").append(wallet.getCardExpiresAt()).append("）");
        }
        return sb.toString();
    }

    /** 0.9 → 9、0.85 → 85。 */
    static String discountText(double discount) {
        int pct = (int) Math.round(discount * 100);
        return pct % 10 == 0 ? String.valueOf(pct / 10) : String.valueOf(pct);
    }
}
