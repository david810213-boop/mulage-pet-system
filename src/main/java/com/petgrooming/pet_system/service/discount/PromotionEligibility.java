package com.petgrooming.pet_system.service.discount;

import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.DiscountRule;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.model.WalkInOrderItem;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.service.CatRewashDiscountService;
import com.petgrooming.pet_system.service.DiscountRuleService;
import com.petgrooming.pet_system.service.PetConsumptionHistoryService;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 這次消費符合哪些服務優惠，依優先順序排列（首次、回洗、多寵、限期活動）。
 * 期間以服務日期判斷：預約看預約日期，現場單看開單日期。除了限期活動，都要綁定會員才查得到紀錄。
 */
@Service
@RequiredArgsConstructor
public class PromotionEligibility {

    private final DiscountRuleService discountRuleService;
    private final PetConsumptionHistoryService petConsumptionHistoryService;
    private final CatRewashDiscountService catRewashDiscountService;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentItemRepository appointmentItemRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final GroomingItemRepository groomingItemRepository;
    private final PetRepository petRepository;

    public List<DiscountRule> forAppointment(Appointment a) {
        Visit visit = new Visit(a.getUser(), a.getPetName(), petType(a), a.getDate(), a.getId(), null,
                Boolean.FALSE.equals(a.getDogFirstVisitDiscount()));
        return eligible(visit, () -> servicesOf(a));
    }

    public List<DiscountRule> forWalkIn(WalkInOrder order) {
        LocalDate date = order.getCreatedAt() != null ? order.getCreatedAt().toLocalDate() : LocalDate.now();
        Visit visit = new Visit(order.getMember(), order.getPetName(), petType(order), date, null, order.getId(),
                Boolean.FALSE.equals(order.getDogFirstVisitDiscount()));
        return eligible(visit, () -> servicesOf(order));
    }

    /**
     * 這筆預約或現場單的 id 分開放（另一個是 null）：查消費紀錄時要排除自己，兩張表的編號會重複。
     * dogFirstVisitOff：狗狗首次體驗暫停期間結帳的舊單，重算明細時不能標成有這個優惠（見 ADR 0027）。
     */
    private record Visit(User member, String petName, PetType petType, LocalDate date, Long appointmentId,
                         Long walkInId, boolean dogFirstVisitOff) {

        Long recordId() {
            return appointmentId != null ? appointmentId : walkInId;
        }
    }

    private List<DiscountRule> eligible(Visit visit, Supplier<List<GroomingItem>> services) {
        return discountRuleService.activeOn(visit.date()).stream()
                .filter(rule -> rule.matches(visit.petType()))
                .filter(rule -> isEligible(rule, visit, services))
                .filter(rule -> rule.comboServiceNames().isEmpty() || rule.comboMetBy(services.get()))
                .toList();
    }

    private boolean isEligible(DiscountRule rule, Visit visit, Supplier<List<GroomingItem>> services) {
        return switch (rule.getType()) {
            case CAMPAIGN -> true;
            case FIRST_VISIT -> visit.member() != null && !(visit.dogFirstVisitOff() && visit.petType() == PetType.DOG)
                    && !petConsumptionHistoryService.hasPriorPaidService(
                    visit.member().getId(), visit.petName(), visit.recordId());
            case REWASH -> visit.member() != null && catRewashDiscountService.isWithinWindow(rule.getWindowDays(),
                    visit.member().getId(), visit.petName(), visit.appointmentId(), visit.walkInId(),
                    visit.date());
            case MULTI_CAT -> visit.member() != null && counts(rule, services.get())
                    && petsOnSameDay(rule, visit).size() >= rule.getMinPets();
            default -> false;
        };
    }

    /** 這位會員同一天符合條件的毛孩名字（未取消的預約與現場單合計，同名只算一次）。 */
    private Set<String> petsOnSameDay(DiscountRule rule, Visit visit) {
        Set<String> pets = new HashSet<>();
        for (Appointment a : appointmentRepository.findByUserIdAndDateAndStatusNotOrderByIdAsc(
                visit.member().getId(), visit.date(), AppointmentStatus.CANCELLED)) {
            if (rule.matches(petType(a)) && counts(rule, servicesOf(a))) {
                pets.add(a.getPetName());
            }
        }
        for (WalkInOrder w : walkInOrderRepository.findByMemberIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                visit.member().getId(), visit.date().atStartOfDay(), visit.date().plusDays(1).atStartOfDay())) {
            if (counts(rule, servicesOf(w)) && rule.matches(petType(w))) {
                pets.add(w.getPetName());
            }
        }
        return pets;
    }

    private static boolean counts(DiscountRule rule, List<GroomingItem> services) {
        return services.stream().anyMatch(item -> rule.isFullGroomOnly()
                ? Boolean.TRUE.equals(item.getFullGroom())
                : rule.appliesTo(item.getPerformanceCategory(), item.isTierAddon()));
    }

    /** 到店開單後以開單項目為準；還沒開單就看顧客預約時選的項目。 */
    private List<GroomingItem> servicesOf(Appointment a) {
        List<AppointmentItem> opened = appointmentItemRepository.findByAppointmentId(a.getId());
        if (!opened.isEmpty()) {
            return findServices(opened.stream().map(AppointmentItem::getGroomingItemId));
        }
        return a.getSelectedItems() == null ? List.of() : List.copyOf(a.getSelectedItems());
    }

    private List<GroomingItem> servicesOf(WalkInOrder order) {
        return order.getItems() == null ? List.of()
                : findServices(order.getItems().stream().map(WalkInOrderItem::getGroomingItemId));
    }

    private List<GroomingItem> findServices(Stream<Long> ids) {
        return groomingItemRepository.findAllById(ids.filter(Objects::nonNull).distinct().toList());
    }

    private static PetType petType(Appointment a) {
        return Stream.of(PetType.values()).filter(t -> t.name().equalsIgnoreCase(a.getPetType())).findFirst().orElse(null);
    }

    /** 現場單沒有記物種：有綁會員時看毛孩檔案，沒有時看開單項目限定的物種。 */
    private PetType petType(WalkInOrder order) {
        if (order.getMember() != null) {
            return petRepository.findByOwnerUsernameAndName(order.getMember().getUsername(), order.getPetName())
                    .map(Pet::getPetType).orElse(null);
        }
        return servicesOf(order).stream().map(GroomingItem::getApplicablePetType).filter(Objects::nonNull)
                .findFirst().orElse(null);
    }
}
