package com.petgrooming.pet_system.service;

import static com.petgrooming.pet_system.support.TestData.bookingRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.dto.FinalCheckRequest;
import com.petgrooming.pet_system.dto.FirstVisitReply;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.FirstVisitAnswer;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.FirstVisitConfirmSettingRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.service.discount.DiscountCalculator;
import com.petgrooming.pet_system.service.discount.SpecialDiscountPolicy;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/** 首次體驗資格確認：核對必答、老客戶標記後的折扣／訂金、貓咪上次洗澡日期、總開關。 */
class FirstVisitConfirmTest extends IntegrationTestBase {

    private static final FirstVisitReply FIRST = new FirstVisitReply(FirstVisitAnswer.FIRST_VISIT, null);
    private static final FirstVisitReply BEFORE = new FirstVisitReply(FirstVisitAnswer.VISITED_BEFORE, null);

    @Autowired private FirstVisitService firstVisitService;
    @Autowired private FirstVisitConfirmService confirmService;
    @Autowired private FirstVisitConfirmSettingRepository settingRepository;
    @Autowired private AppointmentCheckInService checkInService;
    @Autowired private AppointmentService appointmentService;
    @Autowired private DiscountCalculator discountCalculator;
    @Autowired private CatRewashDiscountService catRewashDiscountService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private PetRepository petRepository;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private TestData testData;

    private User staff;
    private User customer;

    @BeforeEach
    void setUp() {
        confirmService.setRequired(true, "test");
        staff = testData.staff();
        customer = testData.customer();
    }

    @AfterEach
    void resetSetting() {
        settingRepository.deleteAll();
    }

    @Test
    void finalCheckIsBlockedUntilAnswered() {
        Appointment a = readyForCheck(testData.dog(customer), "DOG");

        assertThat(firstVisitService.questionForAppointment(a.getId())).isPresent();
        assertThatThrownBy(() -> checkInService.finalCheck(a.getId(), check(), staff.getUsername()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("第一次來店");
        assertThat(reload(a).isFinalCheckDone()).isFalse();
    }

    @Test
    void firstVisitKeepsTheOffer() {
        Appointment a = readyForCheck(testData.dog(customer), "DOG");

        checkInService.finalCheck(a.getId(), check(), FIRST, staff.getUsername());

        assertThat(offer(a, PerformanceCategory.BATH_SMALL)).isEqualTo(DiscountType.FIRST_VISIT);
    }

    @Test
    void visitedBeforeRemovesTheOfferAndIsRememberedOnThePet() {
        PetResponse dog = testData.dog(customer);
        Appointment a = readyForCheck(dog, "DOG");

        checkInService.finalCheck(a.getId(), check(), BEFORE, staff.getUsername());

        assertThat(offer(a, PerformanceCategory.BATH_SMALL)).isNull();
        assertThat(pet(dog).isVisitedBeforeSystem()).isTrue();
        Appointment next = readyForCheck(dog, "DOG");
        assertThat(firstVisitService.questionForAppointment(next.getId())).isEmpty();
        // 同一位家長的新毛孩仍算首次
        Appointment other = readyForCheck(testData.dog(customer), "DOG");
        assertThat(firstVisitService.questionForAppointment(other.getId())).isPresent();
    }

    @Test
    void oldCatGetsRewashOnlyWhenBathedWithinNinetyDays() {
        PetResponse recent = testData.cat(customer);
        PetResponse longAgo = testData.cat(customer);
        Appointment a = readyForCheck(recent, "CAT");
        Appointment b = readyForCheck(longAgo, "CAT");
        LocalDate today = LocalDate.now();
        a.setDate(today);
        b.setDate(today);
        appointmentRepository.save(a);
        appointmentRepository.save(b);

        checkInService.finalCheck(a.getId(), check(),
                new FirstVisitReply(FirstVisitAnswer.VISITED_BEFORE, today.minusDays(30)), staff.getUsername());
        checkInService.finalCheck(b.getId(), check(),
                new FirstVisitReply(FirstVisitAnswer.VISITED_BEFORE, today.minusDays(100)), staff.getUsername());

        assertThat(offer(a, PerformanceCategory.BATH_CAT_S)).isEqualTo(DiscountType.REWASH);
        assertThat(offer(b, PerformanceCategory.BATH_CAT_S)).isNull();
        assertThat(catRewashDiscountService.findLastBathDate(customer.getId(), recent.getName()))
                .contains(today.minusDays(30));
    }

    @Test
    void futureBathDateIsRejected() {
        PetResponse cat = testData.cat(customer);

        assertThatThrownBy(() -> firstVisitService.update(cat.getId(), true, LocalDate.now().plusDays(1), staff))
                .isInstanceOf(BusinessException.class);
        assertThat(pet(cat).isVisitedBeforeSystem()).isFalse();
    }

    @Test
    void markingClearsUnpaidLargeDogDepositAndLaterBookingsNeedNone() {
        PetResponse large = testData.largeDog(customer);
        AppointmentResponse booked = book(large);
        assertThat(booked.getStatus()).isEqualTo(AppointmentStatus.AWAITING_DEPOSIT);

        firstVisitService.update(large.getId(), true, null, staff);

        Appointment after = appointmentRepository.findById(booked.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(AppointmentStatus.PENDING_CONFIRM);
        assertThat(after.getDepositShare()).isZero();
        assertThat(after.getDepositDueAt()).isNull();
        // 新的大型犬仍要付首次訂金
        assertThat(book(testData.largeDog(customer)).getStatus()).isEqualTo(AppointmentStatus.AWAITING_DEPOSIT);
    }

    @Test
    void petWithPaidRecordCannotBeMarked() {
        PetResponse dog = testData.dog(customer);
        Appointment paid = readyForCheck(dog, "DOG");
        paid.setPaid(true);
        appointmentRepository.save(paid);

        assertThat(firstVisitService.viewFor(dog.getId()).editable()).isFalse();
        assertThatThrownBy(() -> firstVisitService.update(dog.getId(), true, null, staff))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void switchedOffAppliesAutomaticallyWithoutAsking() {
        confirmService.setRequired(false, "admin");
        Appointment a = readyForCheck(testData.dog(customer), "DOG");

        assertThat(firstVisitService.questionForAppointment(a.getId())).isEmpty();
        checkInService.finalCheck(a.getId(), check(), staff.getUsername());

        assertThat(offer(a, PerformanceCategory.BATH_SMALL)).isEqualTo(DiscountType.FIRST_VISIT);
    }

    private AppointmentResponse book(PetResponse pet) {
        return appointmentService.book(bookingRequest(pet.getId(), testData.openFutureDate(), LocalTime.NOON),
                customer.getUsername());
    }

    private Appointment readyForCheck(PetResponse pet, String petType) {
        return appointmentRepository.save(Appointment.builder()
                .user(customer).petName(pet.getName()).petType(petType)
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .totalAmount(1000).paid(false).status(AppointmentStatus.IN_PROGRESS)
                .serviceEndedDone(true).finalCheckDone(false)
                .build());
    }

    private static FinalCheckRequest check() {
        FinalCheckRequest req = new FinalCheckRequest();
        req.setNote("狀況良好");
        req.setSignatureData(TestData.SIGNATURE);
        return req;
    }

    private DiscountType offer(Appointment a, PerformanceCategory category) {
        return transactionTemplate.execute(status -> discountCalculator
                .eligibleOffers(appointmentRepository.findById(a.getId()).orElseThrow())
                .offerFor(category).map(SpecialDiscountPolicy::type).orElse(null));
    }

    private Appointment reload(Appointment a) {
        return appointmentRepository.findById(a.getId()).orElseThrow();
    }

    private Pet pet(PetResponse pet) {
        return petRepository.findById(pet.getId()).orElseThrow();
    }
}
