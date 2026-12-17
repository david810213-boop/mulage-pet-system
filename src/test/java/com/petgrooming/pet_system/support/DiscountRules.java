package com.petgrooming.pet_system.support;

import com.petgrooming.pet_system.enums.DiscountScope;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.DiscountRule;

/** 測試用的優惠：既有店家現行的規則，跟遷移檔 V105 寫入的內容相同。 */
public final class DiscountRules {

    private DiscountRules() {
    }

    public static DiscountRule dogFirstVisit() {
        return DiscountRule.builder().type(DiscountType.FIRST_VISIT).name("首次體驗優惠").petType(PetType.DOG)
                .percent(90).scope(DiscountScope.BATH_AND_CARE).build();
    }

    public static DiscountRule catFirstVisit() {
        return DiscountRule.builder().type(DiscountType.FIRST_VISIT).name("首次體驗優惠").petType(PetType.CAT)
                .percent(90).scope(DiscountScope.BATH).roundTail(true).build();
    }

    public static DiscountRule catRewash() {
        return DiscountRule.builder().type(DiscountType.REWASH).name("回洗優惠").publicName("定期養護禮遇")
                .petType(PetType.CAT).percent(90).scope(DiscountScope.BATH).windowDays(90).roundTail(true).build();
    }

    public static DiscountRule multiCat() {
        return DiscountRule.builder().type(DiscountType.MULTI_CAT).name("多貓優惠").petType(PetType.CAT)
                .percent(90).scope(DiscountScope.BATH).minPets(2).fullGroomOnly(true).roundTail(true).build();
    }
}
