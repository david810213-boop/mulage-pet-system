package com.petgrooming.pet_system.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;

/** 體重定價門檻設定表單；數字範圍在後端檢查，不能只靠頁面的欄位限制。 */
public record PricingSettingsRequest(
        @DecimalMin("0") @DecimalMax("200") double catBaseWeightLimit,
        @DecimalMin("0") @DecimalMax("200") double catMidWeightLimit,
        @Min(0) int catMidSurcharge,
        @DecimalMin("0") @DecimalMax("200") double catHighWeightLimit,
        @Min(0) int catHighSurcharge,
        @DecimalMin("0") @DecimalMax("200") double dogLongCoatWeightLimit,
        @DecimalMin("0") @DecimalMax("200") double dogShortCoatWeightLimit) {
}
