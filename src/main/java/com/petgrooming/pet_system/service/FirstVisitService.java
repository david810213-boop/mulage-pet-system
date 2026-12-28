package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.FirstVisitQuestion;
import com.petgrooming.pet_system.dto.FirstVisitReply;
import com.petgrooming.pet_system.dto.VisitedBeforeView;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.FirstVisitAnswer;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.DiscountRule;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 首次體驗資格確認與老客戶標記。
 *
 * 系統只知道上線後的消費，紙本時期的老客戶會被當成第一次來而誤套首次體驗優惠，
 * 所以核對時由店員確認；選了老客戶就記在毛孩檔案，折扣、訂金、可選項目都跟著改用既有客戶的規則
 * （見 PetConsumptionHistoryService 與 docs/adr/0014-first-visit-confirmation.md）。
 */
@Service
@RequiredArgsConstructor
public class FirstVisitService {

    private final FirstVisitConfirmService firstVisitConfirmService;
    private final PetConsumptionHistoryService petConsumptionHistoryService;
    private final PetRepository petRepository;
    private final AppointmentRepository appointmentRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final BookingDepositService bookingDepositService;
    private final OperationLogService operationLogService;
    private final DiscountRuleService discountRuleService;

    // ── 核對 ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Optional<FirstVisitQuestion> questionForAppointment(Long appointmentId) {
        return appointmentRepository.findById(appointmentId).flatMap(this::petToConfirm).map(this::question);
    }

    @Transactional(readOnly = true)
    public Optional<FirstVisitQuestion> questionForWalkIn(Long orderId) {
        return walkInOrderRepository.findById(orderId).flatMap(this::petToConfirm).map(this::question);
    }

    /** 送出核對時呼叫：需要確認卻沒有回答就擋下；不需要確認時忽略回答。 */
    @Transactional
    public void confirm(Appointment appointment, FirstVisitReply reply, User staff) {
        petToConfirm(appointment).ifPresent(pet -> apply(pet, reply, staff, "預約 #" + appointment.getId()));
    }

    @Transactional
    public void confirm(WalkInOrder order, FirstVisitReply reply, User staff) {
        petToConfirm(order).ifPresent(pet -> apply(pet, reply, staff, "現場單 #" + order.getId()));
    }

    private void apply(Pet pet, FirstVisitReply reply, User staff, String source) {
        if (reply.firstVisitAnswer() == null) {
            throw new BusinessException("請先選擇「" + pet.getName() + "」是第一次來店，還是以前來過");
        }
        if (reply.firstVisitAnswer() == FirstVisitAnswer.VISITED_BEFORE) {
            mark(pet, true, reply.lastBathDate(), staff, source);
        } else {
            operationLogService.log(staff, "CUSTOMER", "FIRST_VISIT_CONFIRMED", "毛孩 " + pet.getName(), source);
        }
    }

    private Optional<Pet> petToConfirm(Appointment a) {
        return petToConfirm(a.getUser(), a.getPetName(), a.getId());
    }

    private Optional<Pet> petToConfirm(WalkInOrder o) {
        return petToConfirm(o.getMember(), o.getPetName(), o.getId());
    }

    /**
     * 這張單結帳時系統會判定為首次的毛孩；不是首次、沒綁會員或確認功能關閉時是空的。
     * 從來沒有首次優惠的店不問；優惠暫停時仍要問，初體驗統計與大型犬訂金都靠這個答案（見 ADR 0026）。
     */
    private Optional<Pet> petToConfirm(User owner, String petName, Long orderId) {
        if (owner == null || !firstVisitConfirmService.isRequired()
                || petConsumptionHistoryService.hasPriorPaidService(owner.getId(), petName, orderId)) {
            return Optional.empty();
        }
        return petRepository.findByOwnerUsernameAndName(owner.getUsername(), petName)
                .filter(p -> p.getPetType() == PetType.DOG || p.getPetType() == PetType.CAT)
                .filter(p -> discountRuleService.findActive(DiscountType.FIRST_VISIT, p.getPetType(), LocalDate.now())
                        .isPresent() || discountRuleService.isPaused(DiscountType.FIRST_VISIT, p.getPetType()));
    }

    private FirstVisitQuestion question(Pet pet) {
        LocalDate today = LocalDate.now();
        return new FirstVisitQuestion(pet.getName(),
                discountRuleService.findActive(DiscountType.FIRST_VISIT, pet.getPetType(), today)
                        .map(FirstVisitService::shortOffer).orElse(""),
                discountRuleService.findActive(DiscountType.REWASH, pet.getPetType(), today)
                        .map(rule -> rule.getWindowDays() + " 天內洗過，這次洗澡仍有" + shortOffer(rule)).orElse(null), today);
    }

    /** 「首次體驗優惠」9 折寫成「首次體驗 9 折」。 */
    private static String shortOffer(DiscountRule rule) {
        String name = rule.getName();
        return (name.endsWith("優惠") ? name.substring(0, name.length() - 2) : name) + " " + rule.offerText()
                + (rule.comboServiceNames().isEmpty() ? "" : "（要" + rule.comboText() + "）");
    }

    private boolean hasRewashOffer(Pet pet) {
        return discountRuleService.findActive(DiscountType.REWASH, pet.getPetType(), LocalDate.now()).isPresent();
    }

    // ── 毛孩檔案 ────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public VisitedBeforeView viewFor(Long petId) {
        Pet pet = getPet(petId);
        return new VisitedBeforeView(pet.isVisitedBeforeSystem(), pet.getLastBathBeforeSystem(),
                hasRewashOffer(pet), isEditable(pet), LocalDate.now());
    }

    /** 店員在毛孩檔案標記或取消老客戶。 */
    @Transactional
    public void update(Long petId, boolean visitedBefore, LocalDate lastBathDate, User staff) {
        Pet pet = getPet(petId);
        if (!isEditable(pet)) {
            throw new BusinessException("這隻毛孩在系統裡已經有消費紀錄，不需要標記");
        }
        mark(pet, visitedBefore, lastBathDate, staff, "毛孩檔案");
    }

    /** 有已結帳紀錄後不能再改：明細的優惠標示依目前資料重算，改了會跟當時的實收不一致。 */
    private boolean isEditable(Pet pet) {
        return !petConsumptionHistoryService.hasPaidRecord(pet.getOwner().getId(), pet.getName(), null);
    }

    private void mark(Pet pet, boolean visitedBefore, LocalDate lastBathDate, User staff, String source) {
        boolean keepBathDate = visitedBefore && hasRewashOffer(pet);
        if (keepBathDate && lastBathDate != null && lastBathDate.isAfter(LocalDate.now())) {
            throw new BusinessException("上次洗澡日期不能是未來的日期");
        }
        pet.setVisitedBeforeSystem(visitedBefore);
        pet.setLastBathBeforeSystem(keepBathDate ? lastBathDate : null);
        petRepository.save(pet);
        if (visitedBefore) {
            bookingDepositService.onVisitedBefore(pet.getOwner().getId(), pet.getName());
        }
        operationLogService.log(staff, "CUSTOMER", visitedBefore ? "MARK_VISITED_BEFORE" : "UNMARK_VISITED_BEFORE",
                "毛孩 " + pet.getName(), source + (pet.getLastBathBeforeSystem() == null ? ""
                        : "，上次洗澡 " + pet.getLastBathBeforeSystem()));
    }

    private Pet getPet(Long petId) {
        return petRepository.findById(petId).filter(p -> p.getOwner() != null)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "找不到這隻寵物"));
    }
}
