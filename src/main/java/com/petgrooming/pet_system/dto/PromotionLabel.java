package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.model.DiscountRule;

/**
 * 結帳頁標示這個項目符合哪一種服務優惠。
 *
 * @param name  優惠名稱，例如「首次體驗優惠」
 * @param offer 優惠內容，例如「9 折」「折 $50」
 */
public record PromotionLabel(String name, String offer) {

    public static PromotionLabel of(DiscountRule rule) {
        return rule == null ? null : new PromotionLabel(rule.getName(), rule.offerText());
    }
}
