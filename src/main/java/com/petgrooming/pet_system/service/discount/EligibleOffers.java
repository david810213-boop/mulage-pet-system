package com.petgrooming.pet_system.service.discount;

import com.petgrooming.pet_system.enums.DiscountScope;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.DiscountRule;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 一筆單有資格的服務優惠（依優先順序）。打折的優惠逐項目取最便宜的一種，同價時取排在前面的；
 * 折固定金額的優惠整張單只折一次，跟打折的結果比整張單的金額，取便宜的一種。
 *
 * @param tailRounding 這筆單的優惠價是否去尾數
 */
public record EligibleOffers(List<DiscountRule> rules, boolean tailRounding) {

    public static final EligibleOffers NONE = new EligibleOffers(List.of());

    public EligibleOffers(List<DiscountRule> rules) {
        this(rules, false);
    }

    public boolean isEmpty() {
        return rules.isEmpty();
    }

    /** 應收金額與尾數折讓。 */
    public CheckoutAmount total(List<PriceLine> lines, double memberDiscountRate) {
        return CheckoutAmount.of(resolveAll(lines, memberDiscountRate), tailRounding);
    }

    /** 整張單每個項目實際套用的折扣，順序與傳入的相同。 */
    public List<DiscountResolution> resolveAll(List<PriceLine> lines, double memberDiscountRate) {
        List<DiscountResolution> best = lines.stream().map(line -> resolve(line, memberDiscountRate)).toList();
        for (DiscountRule rule : rules) {
            if (rule.isFixedAmount()) {
                List<DiscountResolution> fixed = withFixedAmount(lines, rule);
                if (total(fixed) < total(best)) {
                    best = fixed;
                }
            }
        }
        return best;
    }

    /** 單一服務項目適用的打折優惠；沒有則為空。 */
    public Optional<DiscountRule> offerFor(PerformanceCategory category) {
        return offerFor(category, false);
    }

    public Optional<DiscountRule> offerFor(PerformanceCategory category, boolean tierAddon) {
        return rules.stream().filter(r -> !r.isFixedAmount() && r.appliesTo(category, tierAddon)).findFirst();
    }

    /** 這個分類的項目是否符合某一種優惠（例如明細標示符合首次體驗，狗貓不分）。 */
    public boolean applies(DiscountType type, PerformanceCategory category) {
        return applies(type, category, false);
    }

    public boolean applies(DiscountType type, PerformanceCategory category, boolean tierAddon) {
        return rules.stream().anyMatch(r -> r.getType() == type && r.appliesTo(category, tierAddon));
    }

    /** 這個項目符合某一種優惠，含「一起消費」指定的服務。 */
    public boolean applies(DiscountType type, PriceLine line) {
        return rules.stream().anyMatch(r -> r.getType() == type
                && (r.appliesTo(line.category(), line.tierAddon()) || isComboService(r, line)));
    }

    /** 這個項目在打折優惠與會員折扣之間擇優。 */
    public DiscountResolution resolve(PriceLine line, double memberDiscountRate) {
        DiscountRule cheapest = null;
        double lowest = Double.MAX_VALUE;
        for (DiscountRule rule : rules) {
            if (rule.isFixedAmount() || !covers(rule, line)) {
                continue;
            }
            double price = DiscountCalculator.resolve(line.price(), rule, false, 1.0, tailRounding).price();
            if (price < lowest) {
                cheapest = rule;
                lowest = price;
            }
        }
        return DiscountCalculator.resolve(line.price(), cheapest, line.memberEligible(), memberDiscountRate, tailRounding);
    }

    /** 固定金額折在最貴的適用項目上，其他項目都是原價；沒有適用項目時全部原價。 */
    private static List<DiscountResolution> withFixedAmount(List<PriceLine> lines, DiscountRule rule) {
        int target = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (covers(rule, lines.get(i)) && (target < 0 || lines.get(i).price() > lines.get(target).price())) {
                target = i;
            }
        }
        List<DiscountResolution> result = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            double price = lines.get(i).price();
            result.add(i == target
                    ? new DiscountResolution(Math.max(0, price - rule.getAmountOff()), rule.getType(), 0, rule)
                    : new DiscountResolution(price, DiscountType.NONE));
        }
        return result;
    }

    /** 自訂金額的項目沿用原本的判斷：分類是洗澡的照樣適用，但「全部服務項目」的優惠不含自訂項目與零售商品。 */
    private static boolean covers(DiscountRule rule, PriceLine line) {
        return isComboService(rule, line)
                || (line.service() || rule.getScope() != DiscountScope.ALL) && rule.appliesTo(line.category(), line.tierAddon());
    }

    /** 「一起消費」指定的服務也享有優惠，不受適用項目限制。 */
    private static boolean isComboService(DiscountRule rule, PriceLine line) {
        return line.service() && line.serviceName() != null && rule.comboServiceNames().contains(line.serviceName());
    }

    private static double total(List<DiscountResolution> lines) {
        return lines.stream().mapToDouble(DiscountResolution::price).sum();
    }
}
