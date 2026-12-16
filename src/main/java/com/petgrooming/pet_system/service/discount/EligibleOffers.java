package com.petgrooming.pet_system.service.discount;

import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PerformanceCategory;

import java.util.List;
import java.util.Optional;

/**
 * 一筆單有資格的服務促銷（依優先順序）。每個項目最多套用一個促銷：取第一個適用這個項目分類的。
 *
 * @param tailRounding 這筆單的促銷價是否去尾數
 */
public record EligibleOffers(List<SpecialDiscountPolicy> policies, boolean tailRounding) {

    public static final EligibleOffers NONE = new EligibleOffers(List.of());

    public EligibleOffers(List<SpecialDiscountPolicy> policies) {
        this(policies, false);
    }

    /** 把逐項目擇優的結果加總成應收金額與尾數折讓。 */
    public CheckoutAmount total(List<DiscountResolution> lines) {
        return CheckoutAmount.of(lines, tailRounding);
    }

    public boolean isEmpty() {
        return policies.isEmpty();
    }

    /** 這個分類的項目可套用的促銷；沒有則為空。 */
    public Optional<SpecialDiscountPolicy> offerFor(PerformanceCategory category) {
        return offerFor(category, false);
    }

    /** 同上；tierAddon 表示這是依體型的加購（見 {@link SpecialDiscountPolicy#appliesTo(PerformanceCategory, boolean)}）。 */
    public Optional<SpecialDiscountPolicy> offerFor(PerformanceCategory category, boolean tierAddon) {
        return policies.stream().filter(p -> p.appliesTo(category, tierAddon)).findFirst();
    }

    /** 這個分類的項目是否符合某一種促銷（例如明細標示「符合首次體驗優惠」，狗貓不分）。 */
    public boolean applies(DiscountType type, PerformanceCategory category) {
        return applies(type, category, false);
    }

    public boolean applies(DiscountType type, PerformanceCategory category, boolean tierAddon) {
        return policies.stream().anyMatch(p -> p.type() == type && p.appliesTo(category, tierAddon));
    }

    /** 這個項目在促銷與會員折扣之間擇優。 */
    public DiscountResolution resolve(double price, PerformanceCategory category,
                                      boolean memberDiscountApplicable, double memberDiscountRate) {
        return resolve(price, category, false, memberDiscountApplicable, memberDiscountRate);
    }

    public DiscountResolution resolve(double price, PerformanceCategory category, boolean tierAddon,
                                      boolean memberDiscountApplicable, double memberDiscountRate) {
        return DiscountCalculator.resolve(price, offerFor(category, tierAddon).orElse(null),
                memberDiscountApplicable, memberDiscountRate, tailRounding);
    }
}
