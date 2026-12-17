package com.petgrooming.pet_system.service.discount;

import com.petgrooming.pet_system.config.StoreRules;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.DiscountRule;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.service.TailRoundingService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 結帳折扣的統一規則：服務優惠與會員儲值折扣「擇優不疊加」。
 *
 * <ul>
 *   <li>服務優惠由店家設定（{@link DiscountRule}），資格判斷在 {@link PromotionEligibility}，不限付款方式</li>
 *   <li>會員折扣只限儲值金付款，且項目本身可享會員折扣（GroomingItem.discountEligible）</li>
 *   <li>兩者都適用時取價格較低者；同價時以服務優惠計</li>
 *   <li>需要去尾數的優惠，用去尾數後的價格比較；會員折扣不去尾數（見 docs/adr/0015-tail-rounding.md）</li>
 * </ul>
 *
 * 背景與取捨見 docs/adr/0004-discount-strategy.md 與 docs/adr/0021-discount-rule.md。
 */
@Component
@RequiredArgsConstructor
public class DiscountCalculator {

    /** 抵銷浮點誤差，避免剛好整除的金額被多捨去一級。 */
    private static final double EPSILON = 1e-6;

    private final PromotionEligibility promotionEligibility;
    private final TailRoundingService tailRoundingService;

    public EligibleOffers eligibleOffers(Appointment appointment) {
        return withCurrentRounding(promotionEligibility.forAppointment(appointment));
    }

    public EligibleOffers eligibleOffers(WalkInOrder order) {
        return withCurrentRounding(promotionEligibility.forWalkIn(order));
    }

    /** 已結帳的單反推折扣種類用：去尾數與否以結帳當下為準，不受之後切換開關影響。 */
    public EligibleOffers eligibleOffers(Appointment appointment, boolean tailRounding) {
        return new EligibleOffers(promotionEligibility.forAppointment(appointment), tailRounding);
    }

    /** 同上，現場單。 */
    public EligibleOffers eligibleOffers(WalkInOrder order, boolean tailRounding) {
        return new EligibleOffers(promotionEligibility.forWalkIn(order), tailRounding);
    }

    private EligibleOffers withCurrentRounding(List<DiscountRule> eligible) {
        return new EligibleOffers(eligible,
                eligible.stream().anyMatch(DiscountRule::isRoundTail) && tailRoundingService.isEnabled());
    }

    /** 不去尾數的擇優。 */
    public static DiscountResolution resolve(double price, DiscountRule promotion,
                                             boolean memberDiscountApplicable, double memberDiscountRate) {
        return resolve(price, promotion, memberDiscountApplicable, memberDiscountRate, false);
    }

    /**
     * 單一項目擇優。
     *
     * @param promotion                這個項目適用的打折優惠；沒有則傳 null
     * @param memberDiscountApplicable 項目可享會員折扣，且本次是儲值金付款
     * @param memberDiscountRate       會員折扣率（例如 0.9）；不適用會員折扣時傳 1.0，不影響結果
     * @param tailRounding             優惠價是否去尾數（只對需要去尾數的優惠有作用）
     */
    public static DiscountResolution resolve(double price, DiscountRule promotion,
                                             boolean memberDiscountApplicable, double memberDiscountRate,
                                             boolean tailRounding) {
        if (promotion != null) {
            DiscountResolution offer = promotionPrice(price, promotion, tailRounding);
            double memberPrice = price * memberDiscountRate;
            return !memberDiscountApplicable || offer.price() <= memberPrice
                    ? offer
                    : new DiscountResolution(memberPrice, DiscountType.MEMBER);
        }
        if (memberDiscountApplicable) {
            return new DiscountResolution(price * memberDiscountRate, DiscountType.MEMBER);
        }
        return new DiscountResolution(price, DiscountType.NONE);
    }

    private static DiscountResolution promotionPrice(double price, DiscountRule promotion, boolean tailRounding) {
        double discounted = price * promotion.rate();
        double rounded = Math.floor((discounted + EPSILON) / StoreRules.TAIL_ROUNDING_UNIT) * StoreRules.TAIL_ROUNDING_UNIT;
        // 折後不到一個單位的小額項目不捨去，否則會變成免費
        if (!tailRounding || !promotion.isRoundTail() || rounded <= 0) {
            return new DiscountResolution(discounted, promotion.getType(), 0, promotion);
        }
        return new DiscountResolution(rounded, promotion.getType(), Math.max(0, discounted - rounded), promotion);
    }
}
