package com.petgrooming.pet_system.service.discount;

import com.petgrooming.pet_system.enums.DiscountType;

/**
 * 單一項目擇優後的價格與實際套用的折扣種類。
 *
 * @param tailRounding 尾數折讓：打折後再捨去的金額，已從 price 扣掉；沒有去尾數時為 0
 */
public record DiscountResolution(double price, DiscountType type, double tailRounding) {

    public DiscountResolution(double price, DiscountType type) {
        this(price, type, 0);
    }
}
