package com.petgrooming.pet_system.support;

import com.petgrooming.pet_system.model.BookingPolicy;

/** 測試用的預約與訂金規則。 */
public final class BookingPolicies {

    private BookingPolicies() {
    }

    /** 既有店家現行的規則，跟遷移檔 V104 寫入的內容相同。測試改過設定後，也用這份還原。 */
    public static BookingPolicy existingStore() {
        BookingPolicy policy = new BookingPolicy();
        policy.setOnlineMinDaysAhead(3);
        policy.setFirstVisitAssessment(true);
        policy.setWeekendPackagesOnly(true);
        policy.setLargeCoatedGapMinutes(120);
        policy.setDepositPerPet(500);
        policy.setDepositLargeDogFirstVisit(1000);
        policy.setDepositLargeDogMinKg(23);
        policy.setDepositAfterNoShow(0);
        policy.setDepositWalletExempt(true);
        policy.setDepositPaymentHours(24);
        policy.setFullRefundHours(72);
        policy.setPartialRefundHours(24);
        policy.setPartialRefundPercent(50);
        policy.setMaxReschedules(1);
        policy.setLateCancelPercent(30);
        policy.setLateCancelHours(24);
        policy.setLateCancelBaseName("精緻洗");
        policy.setLargeDogFromKg(16);
        policy.setLargeCatFromKg(5.9);
        return policy;
    }
}
