package com.petgrooming.pet_system.service.discount;

import com.petgrooming.pet_system.config.StoreRules;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.service.CatFirstVisitDiscountService;
import com.petgrooming.pet_system.service.CatRewashDiscountService;
import com.petgrooming.pet_system.service.DogFirstVisitDiscountService;
import com.petgrooming.pet_system.service.MultiCatDiscountService;
import com.petgrooming.pet_system.service.TailRoundingService;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 結帳折扣的統一規則：服務促銷與會員儲值折扣「擇優不疊加」，逐項目計算。
 *
 * <ul>
 *   <li>服務促銷依優先順序：狗狗首次體驗 → 貓咪首次體驗 → 貓咪 90 天回洗 → 多貓優惠。
 *       前三者實際上互斥；多貓優惠可能跟首次體驗或回洗同時符合，三者都是 9 折，取排在前面的當作標示</li>
 *   <li>會員折扣只限儲值金付款，且項目本身可享會員折扣（GroomingItem.discountEligible）</li>
 *   <li>兩者都適用時取價格較低者；同價時以服務促銷計</li>
 *   <li>貓咪的服務促銷打折後去尾數，用去尾數後的價格比較；會員折扣不去尾數（見 docs/adr/0015-tail-rounding.md）</li>
 * </ul>
 *
 * 背景與取捨見 docs/adr/0004-discount-strategy.md。
 */
@Component
public class DiscountCalculator {

    /** 抵銷浮點誤差，避免剛好整除的金額被多捨去一級。 */
    private static final double EPSILON = 1e-6;

    private final List<SpecialDiscountPolicy> policies;
    private final TailRoundingService tailRoundingService;

    public DiscountCalculator(DogFirstVisitDiscountService dogFirstVisit,
                              CatFirstVisitDiscountService catFirstVisit,
                              CatRewashDiscountService catRewash,
                              MultiCatDiscountService multiCat,
                              TailRoundingService tailRoundingService) {
        this.policies = List.of(dogFirstVisit, catFirstVisit, catRewash, multiCat);
        this.tailRoundingService = tailRoundingService;
    }

    public EligibleOffers eligibleOffers(Appointment appointment) {
        return withCurrentRounding(policies.stream().filter(p -> p.isEligible(appointment)).toList());
    }

    public EligibleOffers eligibleOffers(WalkInOrder order) {
        return withCurrentRounding(policies.stream().filter(p -> p.isEligible(order)).toList());
    }

    /** 已結帳的單反推折扣種類用：去尾數與否以結帳當下為準，不受之後切換開關影響。 */
    public EligibleOffers eligibleOffers(Appointment appointment, boolean tailRounding) {
        return new EligibleOffers(policies.stream().filter(p -> p.isEligible(appointment)).toList(), tailRounding);
    }

    /** 同上，現場單。 */
    public EligibleOffers eligibleOffers(WalkInOrder order, boolean tailRounding) {
        return new EligibleOffers(policies.stream().filter(p -> p.isEligible(order)).toList(), tailRounding);
    }

    private EligibleOffers withCurrentRounding(List<SpecialDiscountPolicy> eligible) {
        return new EligibleOffers(eligible,
                eligible.stream().anyMatch(SpecialDiscountPolicy::roundsTail) && tailRoundingService.isEnabled());
    }

    /** 不去尾數的擇優。 */
    public static DiscountResolution resolve(double price, SpecialDiscountPolicy special,
                                             boolean memberDiscountApplicable, double memberDiscountRate) {
        return resolve(price, special, memberDiscountApplicable, memberDiscountRate, false);
    }

    /**
     * 單一項目擇優。
     *
     * @param special                  這個項目適用的服務促銷；沒有則傳 null
     * @param memberDiscountApplicable 項目可享會員折扣，且本次是儲值金付款
     * @param memberDiscountRate       會員折扣率（例如 0.9）；不適用會員折扣時傳 1.0，不影響結果
     * @param tailRounding             服務促銷價是否去尾數（只對需要去尾數的促銷有作用）
     */
    public static DiscountResolution resolve(double price, SpecialDiscountPolicy special,
                                             boolean memberDiscountApplicable, double memberDiscountRate,
                                             boolean tailRounding) {
        if (special != null) {
            DiscountResolution specialOffer = specialPrice(price, special, tailRounding);
            double memberPrice = price * memberDiscountRate;
            return !memberDiscountApplicable || specialOffer.price() <= memberPrice
                    ? specialOffer
                    : new DiscountResolution(memberPrice, DiscountType.MEMBER);
        }
        if (memberDiscountApplicable) {
            return new DiscountResolution(price * memberDiscountRate, DiscountType.MEMBER);
        }
        return new DiscountResolution(price, DiscountType.NONE);
    }

    private static DiscountResolution specialPrice(double price, SpecialDiscountPolicy special, boolean tailRounding) {
        double discounted = price * special.rate();
        double rounded = Math.floor((discounted + EPSILON) / StoreRules.TAIL_ROUNDING_UNIT) * StoreRules.TAIL_ROUNDING_UNIT;
        // 折後不到一個單位的小額項目不捨去，否則會變成免費
        if (!tailRounding || !special.roundsTail() || rounded <= 0) {
            return new DiscountResolution(discounted, special.type());
        }
        return new DiscountResolution(rounded, special.type(), Math.max(0, discounted - rounded));
    }
}
