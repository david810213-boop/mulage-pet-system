package com.petgrooming.pet_system.service.discount;

import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.model.DiscountRule;

/**
 * 單一項目擇優後的價格與實際套用的折扣。
 *
 * @param tailRounding 尾數折讓：打折後再捨去的金額，已從 price 扣掉；沒有去尾數時為 0
 * @param rule         套用的服務優惠；會員折扣或沒有折扣時是 null
 */
public record DiscountResolution(double price, DiscountType type, double tailRounding, DiscountRule rule) {

    DiscountResolution(double price, DiscountType type) {
        this(price, type, 0, null);
    }

    /** 明細上的折扣名稱，例如「首次體驗優惠」「會員折扣」「原價（不打折）」。 */
    public String label() {
        return rule == null ? type.getLabel() : rule.getName();
    }
}
