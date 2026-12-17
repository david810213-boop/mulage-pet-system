package com.petgrooming.pet_system.service.discount;

import com.petgrooming.pet_system.enums.PerformanceCategory;

/**
 * 要計算折扣的一個項目。
 *
 * @param service        是服務項目（零售商品、自訂金額的項目是 false）
 * @param tierAddon      依體型的加購
 * @param memberEligible 這個項目可享會員儲值折扣，而且這次用儲值金付款
 */
public record PriceLine(double price, PerformanceCategory category, boolean service, boolean tierAddon,
                        boolean memberEligible) {

    public PriceLine withoutMemberDiscount() {
        return new PriceLine(price, category, service, tierAddon, false);
    }
}
