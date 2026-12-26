package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.CatRewashCandidateResponse;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import lombok.RequiredArgsConstructor;
import com.petgrooming.pet_system.service.discount.SpecialDiscountPolicy;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 貓咪 90 天回洗優惠。
 *
 * 規則（依需求文件逐字解讀）：
 *   「貓咪距上次洗澡未滿90天再預約洗澡，結帳自動套用9折；
 *    期間只做非洗澡單項服務視為中斷，重新計算。」
 *
 * 判斷邏輯：
 *   - 只看這隻貓「上一次實際完成的洗澡服務」日期（performanceCategory 為
 *     BATH_CAT_S / BATH_CAT_L 的項目），不是隨便一次到店服務都算。
 *   - 中間如果只做了非洗澡的單項服務（例如純剪指甲），並不會把「上次洗澡日期」
 *     往後推——本來就只看「上一次洗澡」，這句話是在澄清：不要誤把任何到店
 *     服務都當作洗澡處理、進而錯誤延續優惠資格。
 *   - 距離「上一次洗澡」未滿 90 天，這次若又有洗澡項目，該項目打 9 折。
 *
 * 資料來源涵蓋範圍（修正後）：
 *   「預約」（Appointment）與「現場開單」（WalkInOrder）都納入計算——但現場開單
 *   必須「有綁定會員」才算數（沒有會員身分的現場客沒有可追蹤的寵物身分/歷史）。
 *   Appointment 用 (user_id, petName) 配對識別同一隻貓；WalkInOrder 用
 *   (member_id, petName) 配對，兩邊都沿用既有的「文字配對」慣例，
 *   因為兩張表都沒有直接關聯 Pet 實體。WalkInOrder 沒有獨立的服務日期欄位，
 *   以 createdAt 當天的日期視為服務日期。
 */
@Service
@RequiredArgsConstructor
public class CatRewashDiscountService implements SpecialDiscountPolicy {

    public static final int REWASH_WINDOW_DAYS = 90;
    public static final double REWASH_DISCOUNT_RATE = 0.9; // 9 折

    private static final Set<PerformanceCategory> CAT_BATH_CATEGORIES =
            EnumSet.of(PerformanceCategory.BATH_CAT_S, PerformanceCategory.BATH_CAT_L);

    private final AppointmentRepository appointmentRepository;
    private final AppointmentItemRepository appointmentItemRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final PetRepository petRepository;

    // 這個服務項目是否屬於「貓咪洗澡」類別
    public boolean isCatBathItem(GroomingItem item) {
        return item != null && CAT_BATH_CATEGORIES.contains(item.getPerformanceCategory());
    }

    public boolean isCatBathCategory(PerformanceCategory category) {
        return CAT_BATH_CATEGORIES.contains(category);
    }

    /**
     * 這筆預約結帳時，是否符合「距上次洗澡未滿 90 天」優惠資格。
     * 只有貓咪（petType == CAT）才有可能符合。
     */
    public boolean isRewashEligible(Appointment appointment) {
        if (!"CAT".equalsIgnoreCase(appointment.getPetType())) return false;

        return findLastBathDate(appointment.getUser().getId(), appointment.getPetName(),
                appointment.getId(), null, appointment.getDate())
                .map(lastBathDate -> withinWindow(lastBathDate, appointment.getDate()))
                .orElse(false);
    }

    /**
     * 現場開單（有綁定會員）結帳時，是否符合回洗優惠資格。
     * 沒有綁定會員的現場單無法識別是哪隻寵物的歷史紀錄，一律不適用。
     */
    public boolean isRewashEligible(WalkInOrder order) {
        if (order.getMember() == null) return false;

        boolean isCat = petRepository.findByOwnerUsernameAndName(order.getMember().getUsername(), order.getPetName())
                .map(pet -> pet.getPetType() == PetType.CAT)
                .orElse(false);
        if (!isCat) return false;

        LocalDate serviceDate = order.getCreatedAt() != null ? order.getCreatedAt().toLocalDate() : LocalDate.now();
        return findLastBathDate(order.getMember().getId(), order.getPetName(), null, order.getId(), serviceDate)
                .map(lastBathDate -> withinWindow(lastBathDate, serviceDate))
                .orElse(false);
    }

    private boolean withinWindow(LocalDate lastBathDate, LocalDate asOfDate) {
        long daysSince = ChronoUnit.DAYS.between(lastBathDate, asOfDate);
        return daysSince >= 0 && daysSince < REWASH_WINDOW_DAYS;
    }

    /**
     * 這隻貓「上一次完成洗澡服務」的日期，合併「預約」「現場開單（有會員）」與店員補登的上線前洗澡日期取最大值。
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
                .filter(this::hasCatBath)
                .map(Appointment::getDate)
                .forEach(bathDates::add);

        walkInOrderRepository.findByMemberIdAndPetNameAndPaidTrue(personId, petName).stream()
                .filter(w -> !w.getId().equals(excludeWalkInId))
                .filter(w -> w.getCreatedAt() != null && !w.getCreatedAt().toLocalDate().isAfter(asOfDate))
                .filter(w -> w.getItems() != null
                        && w.getItems().stream().anyMatch(item -> isCatBathCategory(item.getPerformanceCategory())))
                .map(w -> w.getCreatedAt().toLocalDate())
                .forEach(bathDates::add);

        petRepository.findLastBathBeforeSystem(personId, petName)
                .filter(d -> !d.isAfter(asOfDate))
                .ifPresent(bathDates::add);

        return bathDates.stream().max(Comparator.naturalOrder());
    }

    /**
     * 這筆預約實際有沒有洗澡：到店開單後以開單項目為準，沒有開單項目的舊資料才看預約時選的項目。
     * 初次現場評估的預約沒有選項目，店員到店才開單，只看預約項目會漏掉。
     */
    private boolean hasCatBath(Appointment appointment) {
        List<AppointmentItem> checkin = appointmentItemRepository.findByAppointmentId(appointment.getId());
        if (!checkin.isEmpty()) {
            return checkin.stream().anyMatch(i -> isCatBathCategory(i.getPerformanceCategory()));
        }
        return appointment.getSelectedItems() != null
                && appointment.getSelectedItems().stream().anyMatch(this::isCatBathItem);
    }

    /**
     * 這隻貓「上一次完成洗澡服務」的日期，供名單頁顯示用
     * （跟 isRewashEligible 共用同一套查詢，只是不用排除某一筆特定紀錄，以今天為基準）。
     */
    public Optional<LocalDate> findLastBathDate(Long userId, String petName) {
        return findLastBathDate(userId, petName, null, null, LocalDate.now());
    }

    /**
     * 全店貓咪回洗名單，供後台篩選 + 匯出。
     * withinWindowOnly：true 只列出「還在 90 天優惠期內」的貓（適合提醒趁優惠期再預約）；
     *                    false 只列出「已經超過 90 天沒回洗」的貓（適合喚回久未到店的客人）；
     *                    null 則列出全部有過洗澡紀錄的貓。
     */
    public List<CatRewashCandidateResponse> listCandidates(List<Pet> allCatPets, Boolean withinWindowOnly) {
        List<CatRewashCandidateResponse> result = new ArrayList<>();
        LocalDate today = LocalDate.now();

        for (Pet pet : allCatPets) {
            if (pet.getOwner() == null) continue; // 理論上不會發生，防呆
            Optional<LocalDate> lastBath = findLastBathDate(pet.getOwner().getId(), pet.getName());
            if (lastBath.isEmpty()) continue; // 從未洗過的貓不列入回洗名單（沒有「回」洗的基準日）

            long daysSince = ChronoUnit.DAYS.between(lastBath.get(), today);
            boolean withinWindow = daysSince >= 0 && daysSince < REWASH_WINDOW_DAYS;

            if (withinWindowOnly != null && withinWindowOnly != withinWindow) continue;

            result.add(new CatRewashCandidateResponse(
                    pet.getId(), pet.getName(),
                    pet.getOwner().getName(), pet.getOwnerPhone(),
                    lastBath.get(), daysSince, withinWindow));
        }

        result.sort(Comparator.comparing(CatRewashCandidateResponse::getLastBathDate).reversed());
        return result;
    }

    // ── SpecialDiscountPolicy：貓咪 90 天回洗優惠（擇優規則見 DiscountCalculator）──

    @Override
    public DiscountType type() {
        return DiscountType.REWASH;
    }

    @Override
    public double rate() {
        return REWASH_DISCOUNT_RATE;
    }

    @Override
    public boolean roundsTail() {
        return true;
    }

    @Override
    public boolean appliesTo(PerformanceCategory category) {
        return isCatBathCategory(category);
    }

    @Override
    public boolean isEligible(Appointment appointment) {
        return isRewashEligible(appointment);
    }

    @Override
    public boolean isEligible(WalkInOrder order) {
        return isRewashEligible(order);
    }
}
