package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.DiscountRuleRequest;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.model.DiscountRule;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.repository.DiscountRuleRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 服務優惠的設定。資格判斷與擇優計算在 service.discount 套件，見 docs/adr/0021-discount-rule.md。 */
@Service
@RequiredArgsConstructor
public class DiscountRuleService {

    /** 折扣同價時，明細標示排在前面的優惠。 */
    private static final List<DiscountType> PRIORITY = List.of(
            DiscountType.FIRST_VISIT, DiscountType.REWASH, DiscountType.MULTI_CAT, DiscountType.CAMPAIGN);
    private static final Comparator<DiscountRule> ORDER = Comparator
            .comparingInt((DiscountRule rule) -> PRIORITY.indexOf(rule.getType())).thenComparing(DiscountRule::getId);

    private final DiscountRuleRepository discountRuleRepository;
    private final GroomingItemRepository groomingItemRepository;

    /** 管理頁：全部優惠，含還沒開始與已經結束的。 */
    @Transactional(readOnly = true)
    public List<DiscountRule> listAll() {
        return discountRuleRepository.findAll().stream().sorted(ORDER).toList();
    }

    /** 「一起消費」可以選的服務名稱：目前的服務項目，加上既有優惠已經選的（服務改名或下架後仍要看得到）。 */
    @Transactional(readOnly = true)
    public List<String> comboChoices() {
        return Stream.concat(groomingItemRepository.findByIsDeletedFalse().stream().map(GroomingItem::offerName),
                        discountRuleRepository.findAll().stream().flatMap(rule -> rule.comboServiceNames().stream()))
                .distinct().sorted().toList();
    }

    /** 這個服務日期適用的優惠，依優先順序。 */
    @Transactional(readOnly = true)
    public List<DiscountRule> activeOn(LocalDate date) {
        return discountRuleRepository.findAll().stream().filter(rule -> rule.isActiveOn(date)).sorted(ORDER).toList();
    }

    /** 這個物種在這一天適用的某一種優惠；有多個時取第一個。 */
    @Transactional(readOnly = true)
    public Optional<DiscountRule> findActive(DiscountType type, PetType petType, LocalDate date) {
        return activeOn(date).stream().filter(rule -> rule.getType() == type && rule.matches(petType)).findFirst();
    }

    /** 以前提供過、目前沒有的優惠（結束日期已過）。沒設定過這種優惠的店是 false。 */
    @Transactional(readOnly = true)
    public boolean isPaused(DiscountType type, PetType petType) {
        LocalDate today = LocalDate.now();
        List<DiscountRule> rules = discountRuleRepository.findAll().stream()
                .filter(rule -> rule.getType() == type && rule.matches(petType)).toList();
        return rules.stream().noneMatch(rule -> rule.isActiveOn(today))
                && rules.stream().anyMatch(rule -> rule.getEndDate() != null && rule.getEndDate().isBefore(today));
    }

    @Transactional
    public DiscountRule create(DiscountRuleRequest req) {
        return save(new DiscountRule(), req);
    }

    /** 回傳改了哪些內容，寫操作紀錄用。 */
    @Transactional
    public String update(Long id, DiscountRuleRequest req) {
        DiscountRule rule = getRule(id);
        String before = describe(rule);
        String after = describe(save(rule, req));
        return before.equals(after) ? "內容沒有變動" : before + " → " + after;
    }

    /** 今天是最後一天，之後的服務日期不再適用。 */
    @Transactional
    public DiscountRule endToday(Long id) {
        DiscountRule rule = getRule(id);
        LocalDate today = LocalDate.now();
        if (rule.getStartDate() != null && rule.getStartDate().isAfter(today)) {
            throw new BusinessException("「" + rule.getName() + "」還沒開始，不需要的話請直接刪除");
        }
        rule.setEndDate(today);
        return discountRuleRepository.save(rule);
    }

    /** 只能刪除還沒開始的優惠：已經用過的刪掉後，以前的消費明細會看不出套用了什麼優惠。 */
    @Transactional
    public String delete(Long id) {
        DiscountRule rule = getRule(id);
        if (rule.getStartDate() == null || !rule.getStartDate().isAfter(LocalDate.now())) {
            throw new BusinessException("「" + rule.getName() + "」已經開始，不能刪除，請改用「今天結束」");
        }
        discountRuleRepository.delete(rule);
        return describe(rule);
    }

    private DiscountRule save(DiscountRule rule, DiscountRuleRequest req) {
        validate(req);
        rule.setType(req.type());
        rule.setName(req.name().trim());
        rule.setPublicName(req.publicName() == null || req.publicName().isBlank() ? null : req.publicName().trim());
        rule.setPetType(req.petType());
        rule.setPercent(req.percent());
        rule.setAmountOff(req.amountOff());
        rule.setScope(req.scope());
        rule.setWindowDays(req.type() == DiscountType.REWASH ? req.windowDays() : null);
        rule.setMinPets(req.type() == DiscountType.MULTI_CAT ? req.minPets() : null);
        rule.setFullGroomOnly(req.type() == DiscountType.MULTI_CAT && req.fullGroomOnly());
        rule.setRoundTail(req.percent() != null && req.roundTail());
        rule.setComboServices(req.comboServices() == null || req.comboServices().isEmpty() ? null
                : req.comboServices().stream().distinct().collect(Collectors.joining("\n")));
        rule.setStartDate(req.startDate());
        rule.setEndDate(req.endDate());
        return discountRuleRepository.save(rule);
    }

    private static void validate(DiscountRuleRequest req) {
        if (!PRIORITY.contains(req.type())) {
            throw new BusinessException("請選擇優惠種類");
        }
        if ((req.percent() == null) == (req.amountOff() == null)) {
            throw new BusinessException("請填寫折數或折扣金額其中一種");
        }
        if (req.petType() == PetType.OTHER) {
            throw new BusinessException("適用毛孩請選狗、貓或全部");
        }
        if (req.type() == DiscountType.REWASH && req.windowDays() == null) {
            throw new BusinessException("回洗優惠請填寫距離上次洗澡未滿幾天");
        }
        if (req.type() == DiscountType.MULTI_CAT && req.minPets() == null) {
            throw new BusinessException("多寵優惠請填寫同一天至少幾隻");
        }
        if (req.startDate() != null && req.endDate() != null && req.endDate().isBefore(req.startDate())) {
            throw new BusinessException("結束日期不能早於開始日期");
        }
        if (req.comboServices() != null && String.join("\n", req.comboServices()).length() > 1000) {
            throw new BusinessException("一起消費的服務選太多了，請減少幾項");
        }
        if (req.type() == DiscountType.CAMPAIGN && req.endDate() == null) {
            throw new BusinessException("限期活動請填寫結束日期");
        }
    }

    private DiscountRule getRule(Long id) {
        return discountRuleRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到這個優惠，可能已經被刪除"));
    }

    public static String describe(DiscountRule rule) {
        StringBuilder text = new StringBuilder(rule.getName()).append("（")
                .append(rule.getPetType() == null ? "狗與貓" : rule.getPetType().getDescription())
                .append("，").append(rule.offerText()).append("，").append(rule.getScope().getLabel());
        if (rule.getWindowDays() != null) {
            text.append("，未滿 ").append(rule.getWindowDays()).append(" 天");
        }
        if (rule.getMinPets() != null) {
            text.append("，同一天 ").append(rule.getMinPets()).append(" 隻以上");
        }
        if (rule.isFullGroomOnly()) {
            text.append("，只算大美容");
        }
        List<String> combo = rule.comboServiceNames();
        if (!combo.isEmpty()) {
            // 操作紀錄有長度上限，只列前三項
            text.append("，洗澡要搭配 ").append(String.join("／", combo.subList(0, Math.min(3, combo.size()))));
            if (combo.size() > 3) {
                text.append(" 等 ").append(combo.size()).append(" 項其中一項");
            }
        }
        if (rule.isRoundTail()) {
            text.append("，去尾數");
        }
        return text.append("，").append(rule.getStartDate() == null ? "不限" : rule.getStartDate())
                .append("～").append(rule.getEndDate() == null ? "不限" : rule.getEndDate()).append("）").toString();
    }
}
