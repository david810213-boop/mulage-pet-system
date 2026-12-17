package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.config.StoreRules;
import com.petgrooming.pet_system.service.discount.CheckoutAmount;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 結帳頁的儲值金預覽（預約結帳、現場單結帳共用）。扣款金額直接用實際結帳的計算，兩邊不會不一致。 */
@Service
@RequiredArgsConstructor
public class CheckoutPreviewService {

    private final WalletService walletService;
    private final PaymentService paymentService;
    private final WalkInPaymentService walkInPaymentService;

    /** 結帳頁顯示的會員儲值金資訊與「用儲值金付款」的預估扣款金額。 */
    public record WalletPreview(Integer balance, boolean lowBalance, double discount,
                                boolean discountActive, int finalAmount) {
    }

    // 不能用 readOnly：顧客還沒有錢包時，walletService.getWallet() 會順便建立一個
    @Transactional
    public WalletPreview forAppointment(String memberUsername, Long appointmentId) {
        return preview(memberUsername, paymentService.previewWalletAmount(appointmentId));
    }

    @Transactional
    public WalletPreview forWalkIn(String memberUsername, Long orderId) {
        return preview(memberUsername, walkInPaymentService.previewWallet(orderId).map(CheckoutAmount::amount).orElse(0));
    }

    private WalletPreview preview(String memberUsername, int finalAmount) {
        var wallet = walletService.getWallet(memberUsername);
        double discount = wallet.getDiscount();
        return new WalletPreview(
                wallet.getBalance(),
                wallet.getBalance() < StoreRules.WALLET_LOW_BALANCE_THRESHOLD,
                discount,
                wallet.isCardActive() && discount < 1.0,
                finalAmount);
    }
}
