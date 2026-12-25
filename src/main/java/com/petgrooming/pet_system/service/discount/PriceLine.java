package com.petgrooming.pet_system.service.discount;

import com.petgrooming.pet_system.enums.PerformanceCategory;

/**
 * 要計算折扣的一個項目。
 *
 * @param service        是服務項目（零售商品、自訂金額的項目是 false）
 * @param tierAddon      依體型的加購
 * @param memberEligible 這個項目可享會員儲值折扣，而且這次用儲值金付款
 * @param serviceName    服務名稱（GroomingItem.offerName）；沒有對應服務項目時是 null
 */
public record PriceLine(double price, PerformanceCategory category, boolean service, boolean tierAddon,
                        boolean memberEligible, String serviceName) {

    /** 不需要判斷「一起消費」優惠的項目。 */
    public PriceLine(double price, PerformanceCategory category, boolean service, boolean tierAddon,
                     boolean memberEligible) {
        this(price, category, service, tierAddon, memberEligible, null);
    }

    public PriceLine withoutMemberDiscount() {
        return new PriceLine(price, category, service, tierAddon, false, serviceName);
    }
}
