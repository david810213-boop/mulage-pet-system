package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.model.MemberTier;

/** 一個會員卡等級；holders 是目前持有這張卡的會員數，只有管理頁會帶。 */
public record MemberTierResponse(Long id, String code, String name, int minAmount, int discountPercent, int bonus,
                                 Integer validMonths, boolean memberPrice, Integer retailPercent, boolean available,
                                 Long holders) {

    public static MemberTierResponse from(MemberTier tier, Long holders) {
        return new MemberTierResponse(tier.getId(), tier.getCode(), tier.getName(), tier.getMinAmount(),
                tier.getDiscountPercent(), tier.getBonus(), tier.getValidMonths(), tier.isMemberPrice(),
                tier.getRetailPercent(), tier.isAvailable(), holders);
    }
}
