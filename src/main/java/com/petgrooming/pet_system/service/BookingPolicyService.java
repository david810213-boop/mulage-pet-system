package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.BookingPolicyRequest;
import com.petgrooming.pet_system.enums.PetSizeCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.BookingPolicy;
import com.petgrooming.pet_system.model.SizeThresholds;
import com.petgrooming.pet_system.repository.BookingPolicyRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 預約與訂金規則、體型分界的設定，見 docs/adr/0020-booking-policy.md。 */
@Service
@RequiredArgsConstructor
public class BookingPolicyService {

    private final BookingPolicyRepository bookingPolicyRepository;
    private final PetRepository petRepository;

    public BookingPolicy current() {
        return bookingPolicyRepository.findById(BookingPolicy.SINGLE_ID).orElseGet(BookingPolicy::new);
    }

    /** 規則的說明文字。 */
    public BookingRuleText text() {
        return new BookingRuleText(current());
    }

    /** 顧客線上可以預約的最早日期。 */
    public LocalDate earliestOnlineDate() {
        return LocalDate.now().plusDays(current().getOnlineMinDaysAhead());
    }

    public SizeThresholds sizes() {
        return current().sizes();
    }

    /** @return 有變動的項目說明（改前與改後），寫操作紀錄用 */
    @Transactional
    public List<String> update(BookingPolicyRequest form, String username) {
        if (form.getPartialRefundHours() > form.getFullRefundHours()) {
            throw new BusinessException("部分退款的時數不能大於全額退款的時數");
        }
        BookingPolicy p = current();
        SizeThresholds sizesBefore = p.sizes();
        List<String> changes = new ArrayList<>();
        applyBookingRules(changes, p, form);
        applyDepositRules(changes, p, form);
        applyCancelRules(changes, p, form);
        change(changes, "大型犬從幾公斤起", p.getLargeDogFromKg(), form.getLargeDogFromKg(), p::setLargeDogFromKg);
        change(changes, "大貓從幾公斤起", p.getLargeCatFromKg(), form.getLargeCatFromKg(), p::setLargeCatFromKg);
        if (changes.isEmpty()) {
            return changes;
        }
        p.setUpdatedAt(LocalDateTime.now());
        p.setUpdatedBy(username);
        bookingPolicyRepository.save(p);
        if (!p.sizes().equals(sizesBefore)) {
            reclassifyPets(p.sizes());
        }
        return changes;
    }

    private static void applyBookingRules(List<String> changes, BookingPolicy p, BookingPolicyRequest form) {
        change(changes, "最早可預約天數", p.getOnlineMinDaysAhead(), form.getOnlineMinDaysAhead(), p::setOnlineMinDaysAhead);
        change(changes, "第一次來只選時段", p.isFirstVisitAssessment(), form.isFirstVisitAssessment(), p::setFirstVisitAssessment);
        change(changes, "週末只能選套餐", p.isWeekendPackagesOnly(), form.isWeekendPackagesOnly(), p::setWeekendPackagesOnly);
        change(changes, "大型長毛犬間隔分鐘", p.getLargeCoatedGapMinutes(), form.getLargeCoatedGapMinutes(),
                p::setLargeCoatedGapMinutes);
        String extraNotice = normalize(form.getExtraNotice());
        if (!Objects.equals(p.getExtraNotice(), extraNotice)) {
            // 內文可能很長，操作紀錄只記有改過
            changes.add(extraNotice == null ? "預約須知補充說明：已清空" : "預約須知補充說明：已修改");
            p.setExtraNotice(extraNotice);
        }
    }

    private static void applyDepositRules(List<String> changes, BookingPolicy p, BookingPolicyRequest form) {
        change(changes, "同一天多位訂金", p.getDepositPerPet(), form.getDepositPerPet(), p::setDepositPerPet);
        change(changes, "首次大型犬訂金", p.getDepositLargeDogFirstVisit(), form.getDepositLargeDogFirstVisit(),
                p::setDepositLargeDogFirstVisit);
        change(changes, "首次大型犬訂金的體重", p.getDepositLargeDogMinKg(), form.getDepositLargeDogMinKg(),
                p::setDepositLargeDogMinKg);
        change(changes, "未到紀錄後的訂金", p.getDepositAfterNoShow(), form.getDepositAfterNoShow(), p::setDepositAfterNoShow);
        change(changes, "儲值金會員免訂金", p.isDepositWalletExempt(), form.isDepositWalletExempt(), p::setDepositWalletExempt);
        change(changes, "訂金付款期限（小時）", p.getDepositPaymentHours(), form.getDepositPaymentHours(),
                p::setDepositPaymentHours);
    }

    private static void applyCancelRules(List<String> changes, BookingPolicy p, BookingPolicyRequest form) {
        change(changes, "全額退款（小時）", p.getFullRefundHours(), form.getFullRefundHours(), p::setFullRefundHours);
        change(changes, "部分退款（小時）", p.getPartialRefundHours(), form.getPartialRefundHours(), p::setPartialRefundHours);
        change(changes, "部分退款比例", p.getPartialRefundPercent(), form.getPartialRefundPercent(),
                p::setPartialRefundPercent);
        change(changes, "改期次數", p.getMaxReschedules(), form.getMaxReschedules(), p::setMaxReschedules);
        change(changes, "臨時取消扣款比例", p.getLateCancelPercent(), form.getLateCancelPercent(), p::setLateCancelPercent);
        change(changes, "臨時取消時間（小時）", p.getLateCancelHours(), form.getLateCancelHours(), p::setLateCancelHours);
        change(changes, "臨時取消扣款依據", p.getLateCancelBaseName(), form.getLateCancelBaseName().trim(),
                p::setLateCancelBaseName);
    }

    /** 毛孩的體型在存檔時就寫進資料，分界改了要一起重算。 */
    private void reclassifyPets(SizeThresholds sizes) {
        petRepository.updateSizeBelow(PetType.DOG, sizes.largeDogFromKg(), PetSizeCategory.SMALL_DOG);
        petRepository.updateSizeFrom(PetType.DOG, sizes.largeDogFromKg(), PetSizeCategory.LARGE_DOG);
        petRepository.updateSizeBelow(PetType.CAT, sizes.largeCatFromKg(), PetSizeCategory.SMALL_CAT);
        petRepository.updateSizeFrom(PetType.CAT, sizes.largeCatFromKg(), PetSizeCategory.LARGE_CAT);
    }

    private static <T> void change(List<String> changes, String label, T before, T after, Consumer<T> setter) {
        if (!Objects.equals(before, after)) {
            changes.add(label + "：" + display(before) + " → " + display(after));
            setter.accept(after);
        }
    }

    private static String display(Object value) {
        if (value instanceof Boolean enabled) {
            return enabled ? "是" : "否";
        }
        return value == null ? "（空白）" : value.toString();
    }

    private static String normalize(String text) {
        return text == null || text.isBlank() ? null : text.replace("\r\n", "\n").trim();
    }
}
