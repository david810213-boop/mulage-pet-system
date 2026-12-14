package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.petgrooming.pet_system.enums.PaymentMethod;
import lombok.Data;

// 結帳請求
@Data
public class CheckoutRequest {
    @Schema(description = "CASH / CREDIT_CARD / LINE_PAY")
    private PaymentMethod paymentMethod;

    @Schema(description = "true：先扣光儲值金餘額，差額用 paymentMethod（現金或 LINE Pay）付，照原價不打會員折扣")
    private boolean useWalletBalance;
}