package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.CatRewashCandidateResponse;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.DiscountRule;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.model.WalkInOrderItem;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * 洗澡紀錄：上一次洗澡的日期、是否在回洗優惠期間內，以及後台的貓咪回洗名單。
 *
 * 店家規則：「貓咪距上次洗澡未滿90天再預約洗澡，結帳自動套用9折；期間只做非洗澡單項服務視為中斷，重新計算。」
 * 天數與折數由店家在「優惠規則」設定。只看上一次實際完成的洗澡，中間只做單項服務（例如純剪指甲）不會把日期往後推。
 *
 * 「預約」與「現場開單」都納入計算，但現場開單必須有綁定會員才算數（沒有會員身分的現場客沒有可追蹤的歷史）。
 * 兩張表都沒有直接關聯 Pet 實體，用（會員, 毛孩名字）配對識別同一隻。現場單以開單當天的日期視為服務日期。
 */
@Service
@RequiredArgsConstructor
public class CatRewashDiscountService {

    /** 店家沒有回洗優惠時，名單仍以這個天數分成近期洗過與很久沒來。 */
    private static final int DEFAULT_WINDOW_DAYS = 90;

    private static final Set<PerformanceCategory> BATH_CATEGORIES = EnumSet.of(
            PerformanceCategory.BATH_CAT_S, PerformanceCategory.BATH_CAT_L,
            PerformanceCategory.BATH_SMALL, PerformanceCategory.BATH_LARGE);

    private final AppointmentRepository appointmentRepository;
    private final AppointmentItemRepository appointmentItemRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final PetRepository petRepository;
    private final GroomingItemRepository groomingItemRepository;
    private final DiscountRuleService discountRuleService;

    /** 洗澡，或品種價目表的「洗澡＋剪毛」。 */
    private static boolean isBath(GroomingItem item) {
        return item != null && (BATH_CATEGORIES.contains(item.getPerformanceCategory())
                || (item.isPetSpecific() && Boolean.TRUE.equals(item.getFullGroom())));
    }

    private boolean hasBath(WalkInOrder order) {
        return order.getItems() != null && hasBath(order.getItems(), WalkInOrderItem::getPerformanceCategory,
                WalkInOrderItem::getGroomingItemId);
    }

    /**
     * 這筆預約實際有沒有洗澡：到店開單後以開單項目為準，沒有開單項目的舊資料才看預約時選的項目。
     * 初次現場評估的預約沒有選項目，店員到店才開單，只看預約項目會漏掉。
     */
    private boolean hasBath(Appointment appointment) {
        List<AppointmentItem> opened = appointmentItemRepository.findByAppointmentId(appointment.getId());
        if (!opened.isEmpty()) {
            return hasBath(opened, AppointmentItem::getPerformanceCategory, AppointmentItem::getGroomingItemId);
        }
        return appointment.getSelectedItems() != null
                && appointment.getSelectedItems().stream().anyMatch(CatRewashDiscountService::isBath);
    }

    private <T> boolean hasBath(List<T> items, Function<T, PerformanceCategory> category, Function<T, Long> itemId) {
        if (items.stream().anyMatch(item -> BATH_CATEGORIES.contains(category.apply(item)))) {
            return true;
        }
        // 開單項目只存分類，「洗澡＋剪毛」要回頭查服務項目才分得出來
        List<Long> trims = items.stream()
                .filter(item -> category.apply(item) == PerformanceCategory.TRIM && itemId.apply(item) != null)
                .map(itemId).toList();
        return !trims.isEmpty()
                && groomingItemRepository.findAllById(trims).stream().anyMatch(CatRewashDiscountService::isBath);
    }

    /**
     * 服務日期距離上一次洗澡未滿 windowDays 天；沒有洗澡紀錄時是 false。
     * appointmentId、walkInId 是這次的預約或現場單（另一個傳 null），不能把自己當成上次洗澡。
     */
    public boolean isWithinWindow(int windowDays, Long memberId, String petName, Long appointmentId, Long walkInId,
                                  LocalDate serviceDate) {
        return findLastBathDate(memberId, petName, appointmentId, walkInId, serviceDate)
                .map(lastBath -> isWithinWindow(windowDays, ChronoUnit.DAYS.between(lastBath, serviceDate)))
                .orElse(false);
    }

    private static boolean isWithinWindow(int windowDays, long daysSince) {
        return daysSince >= 0 && daysSince < windowDays;
    }

    /** 貓咪回洗優惠目前的天數，名單頁分類用。 */
    public int catWindowDays() {
        return discountRuleService.findActive(DiscountType.REWASH, PetType.CAT, LocalDate.now())
                .map(DiscountRule::getWindowDays).orElse(DEFAULT_WINDOW_DAYS);
    }

    /**
     * 這隻毛孩「上一次完成洗澡服務」的日期，合併「預約」「現場開單（有會員）」與店員補登的上線前洗澡日期取最大值。
     * 要排除正在處理的這一筆：已結帳的單反推折扣標示時，不能把自己當成上次洗澡。
     * 預約與現場單是不同表、編號會重複，所以分開傳。
     */
    private Optional<LocalDate> findLastBathDate(Long personId, String petName,
                                                  Long excludeAppointmentId, Long excludeWalkInId,
                                                  LocalDate asOfDate) {
        List<LocalDate> bathDates = new ArrayList<>();

        appointmentRepository.findByUserIdAndPetNameAndPaidTrue(personId, petName).stream()
                .filter(a -> !a.getId().equals(excludeAppointmentId))
                .filter(a -> !a.getDate().isAfter(asOfDate))
                .filter(this::hasBath)
                .map(Appointment::getDate)
                .forEach(bathDates::add);

        walkInOrderRepository.findByMemberIdAndPetNameAndPaidTrue(personId, petName).stream()
                .filter(w -> !w.getId().equals(excludeWalkInId))
                .filter(w -> w.getCreatedAt() != null && !w.getCreatedAt().toLocalDate().isAfter(asOfDate))
                .filter(this::hasBath)
                .map(w -> w.getCreatedAt().toLocalDate())
                .forEach(bathDates::add);

        petRepository.findLastBathBeforeSystem(personId, petName)
                .filter(d -> !d.isAfter(asOfDate))
                .ifPresent(bathDates::add);

        return bathDates.stream().max(Comparator.naturalOrder());
    }

    /**
     * 這隻貓「上一次完成洗澡服務」的日期，供名單頁顯示用
     * （跟優惠資格共用同一套查詢，只是不用排除某一筆特定紀錄，以今天為基準）。
     */
    public Optional<LocalDate> findLastBathDate(Long userId, String petName) {
        return findLastBathDate(userId, petName, null, null, LocalDate.now());
    }

    /**
     * 全店貓咪回洗名單，供後台篩選 + 匯出。
     * withinWindowOnly：true 只列出「還在優惠期內」的貓（適合提醒趁優惠期再預約）；
     *                    false 只列出「已經超過優惠期沒回洗」的貓（適合喚回久未到店的客人）；
     *                    null 則列出全部有過洗澡紀錄的貓。
     */
    public List<CatRewashCandidateResponse> listCandidates(List<Pet> allCatPets, Boolean withinWindowOnly) {
        List<CatRewashCandidateResponse> result = new ArrayList<>();
        LocalDate today = LocalDate.now();
        int windowDays = catWindowDays();

        for (Pet pet : allCatPets) {
            if (pet.getOwner() == null) continue; // 理論上不會發生，防呆
            Optional<LocalDate> lastBath = findLastBathDate(pet.getOwner().getId(), pet.getName());
            if (lastBath.isEmpty()) continue; // 從未洗過的貓不列入回洗名單（沒有「回」洗的基準日）

            long daysSince = ChronoUnit.DAYS.between(lastBath.get(), today);
            boolean withinWindow = isWithinWindow(windowDays, daysSince);

            if (withinWindowOnly != null && withinWindowOnly != withinWindow) continue;

            result.add(new CatRewashCandidateResponse(
                    pet.getId(), pet.getName(),
                    pet.getOwner().getName(), pet.getOwnerPhone(),
                    lastBath.get(), daysSince, withinWindow));
        }

        result.sort(Comparator.comparing(CatRewashCandidateResponse::getLastBathDate).reversed());
        return result;
    }
}
