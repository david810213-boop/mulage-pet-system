package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.config.StoreRules;
import com.petgrooming.pet_system.dto.PetDiscountStatusResponse;
import com.petgrooming.pet_system.dto.PetDiscountStatusResponse.Promotion;
import com.petgrooming.pet_system.enums.DiscountScope;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.model.DiscountRule;
import com.petgrooming.pet_system.model.Pet;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * LIFF 預約頁顯示的寵物折扣資格：距上次洗澡幾天、優惠期內或已過期，
 * 以及服務項目要不要顯示「原價劃掉＋折扣價」。
 *
 * 多寵優惠要看當天所有預約，選項目時還不能確定，所以不在這裡顯示，結帳時自動套用。
 */
@Service
@RequiredArgsConstructor
public class PetDiscountStatusService {

    private final PetService petService;
    private final PetConsumptionHistoryService petConsumptionHistoryService;
    private final CatRewashDiscountService catRewashDiscountService;
    private final DiscountRuleService discountRuleService;
    private final FirstVisitConfirmService firstVisitConfirmService;
    private final WalletService walletService;
    private final TailRoundingService tailRoundingService;

    /**
     * @param referenceDate 判斷優惠期間與距上次洗澡天數的基準日：應該用顧客實際選的預約日期，
     *                      不是永遠用今天——例如選了好幾個月後的日期，到那天早就超過期限，不該顯示符合資格
     */
    // 不能用 readOnly：顧客還沒有錢包時，walletService.getWallet() 會順便建立一個
    @Transactional
    public PetDiscountStatusResponse statusFor(Long petId, String username, LocalDate referenceDate) {
        petService.assertOwnership(petId, username);
        Pet pet = petService.getPetEntity(petId);
        Long ownerId = pet.getOwner().getId();
        List<DiscountRule> rules = discountRuleService.activeOn(referenceDate).stream()
                .filter(rule -> rule.matches(pet.getPetType())).toList();

        boolean firstVisit = !petConsumptionHistoryService.hasPriorPaidService(ownerId, pet.getName(), null);
        Optional<DiscountRule> rewash = rules.stream().filter(r -> r.getType() == DiscountType.REWASH).findFirst();
        Long lastBathDaysAgo = rewash.flatMap(r -> catRewashDiscountService.findLastBathDate(ownerId, pet.getName()))
                .map(lastBath -> ChronoUnit.DAYS.between(lastBath, referenceDate)).orElse(null);
        boolean rewashEligible = rewash.isPresent() && isWithin(lastBathDaysAgo, rewash.get());

        // 首次體驗的資格要到店由店員確認時只提示有這個優惠，不給折扣率，避免顧客先看到優惠價、到店卻不適用
        Optional<DiscountRule> toConfirm = firstVisit && firstVisitConfirmService.isRequired()
                ? rules.stream().filter(r -> r.getType() == DiscountType.FIRST_VISIT).findFirst() : Optional.empty();
        List<DiscountRule> eligible = rules.stream().filter(rule -> switch (rule.getType()) {
            case FIRST_VISIT -> firstVisit && toConfirm.isEmpty();
            case REWASH -> isWithin(lastBathDaysAgo, rule);
            case CAMPAIGN -> true;
            default -> false;
        }).toList();

        PetDiscountStatusResponse.PetDiscountStatusResponseBuilder status = PetDiscountStatusResponse.builder()
                .petType(pet.getPetType().name())
                .firstVisitEligible(firstVisit)
                .rewashEligible(rewashEligible)
                .lastBathDaysAgo(lastBathDaysAgo)
                .rewashWindowDays(rewash.map(DiscountRule::getWindowDays).orElse(null))
                .rewashLabel(rewash.map(DiscountRule::displayNameForCustomer).orElse(null))
                .memberDiscountRate(walletService.getWallet(pet.getOwner().getUsername()).getDiscount())
                .fixedDiscountNotice(fixedNotice(eligible));
        return addPromotions(status, toConfirm, eligible).build();
    }

    private static boolean isWithin(Long daysSince, DiscountRule rule) {
        return daysSince != null && daysSince >= 0 && daysSince < rule.getWindowDays();
    }

    private PetDiscountStatusResponse.PetDiscountStatusResponseBuilder addPromotions(
            PetDiscountStatusResponse.PetDiscountStatusResponseBuilder status, Optional<DiscountRule> toConfirm,
            List<DiscountRule> eligible) {
        boolean rounding = tailRoundingService.isEnabled();
        List<Promotion> promotions = eligible.stream().filter(rule -> !needsWholeOrder(rule))
                .map(rule -> promotion(rule, rounding)).toList();
        if (toConfirm.isPresent() || promotions.isEmpty()) {
            return status.specialDiscountLabel(toConfirm.map(PetDiscountStatusService::confirmNotice).orElse(null))
                    .specialDiscountCategories(List.of()).otherPromotions(promotions);
        }
        Promotion first = promotions.get(0);
        return status.specialDiscountLabel(first.label()).specialDiscountRate(first.rate())
                .specialDiscountCategories(first.categories()).specialDiscountTierAddons(first.tierAddons())
                .specialDiscountAllServices(first.allServices()).specialDiscountRoundTo(first.roundTo())
                .otherPromotions(promotions.subList(1, promotions.size()));
    }

    private static Promotion promotion(DiscountRule rule, boolean rounding) {
        return new Promotion(rule.displayNameForCustomer(), rule.rate(),
                rule.getScope().categories(rule.getPetType()).stream().map(Enum::name).toList(),
                rule.getScope() == DiscountScope.BATH_AND_CARE, rule.getScope() == DiscountScope.ALL,
                rule.isRoundTail() && rounding ? StoreRules.TAIL_ROUNDING_UNIT : null);
    }

    private static String confirmNotice(DiscountRule rule) {
        return "首次來店" + (rule.isFixedAmount() ? "" : "享 ") + rule.offerText() + comboSuffix(rule) + "，到店確認資格後套用";
    }

    private static String fixedNotice(List<DiscountRule> eligible) {
        String notice = eligible.stream().filter(PetDiscountStatusService::needsWholeOrder)
                .map(rule -> rule.displayNameForCustomer() + "：" + (rule.isFixedAmount() ? "結帳時整張單" : "結帳時")
                        + rule.offerText() + comboSuffix(rule))
                .collect(Collectors.joining("；"));
        return notice.isEmpty() ? null : notice;
    }

    /** 要看整張單才知道適不適用的優惠，預約頁只顯示說明，不改單項價格。 */
    private static boolean needsWholeOrder(DiscountRule rule) {
        return rule.isFixedAmount() || !rule.comboServiceNames().isEmpty();
    }

    private static String comboSuffix(DiscountRule rule) {
        return rule.comboServiceNames().isEmpty() ? "" : "（要" + rule.comboText() + "）";
    }
}
