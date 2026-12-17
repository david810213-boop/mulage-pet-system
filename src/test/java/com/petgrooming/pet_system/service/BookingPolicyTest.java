package com.petgrooming.pet_system.service;

import static com.petgrooming.pet_system.support.TestData.bookingRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.petgrooming.pet_system.dto.AppointmentRequest;
import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.dto.BookingPolicyRequest;
import com.petgrooming.pet_system.dto.CancelAppointmentRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PetSizeCategory;
import com.petgrooming.pet_system.exception.AppointmentException;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.BookingPolicy;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.BookingPolicyRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.support.BookingPolicies;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 改了「預約與訂金規則」之後，預約、訂金、取消與體型的行為跟著改變。 */
class BookingPolicyTest extends IntegrationTestBase {

    private static final LocalTime NOON = LocalTime.NOON;

    @Autowired private BookingPolicyService bookingPolicyService;
    @Autowired private BookingPolicyRepository bookingPolicyRepository;
    @Autowired private AppointmentService appointmentService;
    @Autowired private AppointmentQueryService appointmentQueryService;
    @Autowired private BookingDepositService bookingDepositService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private PetRepository petRepository;
    @Autowired private PetService petService;
    @Autowired private TestData testData;

    @AfterEach
    void restore() {
        BookingPolicyRequest original = BookingPolicyRequest.from(BookingPolicies.existingStore());
        bookingPolicyService.update(original, "test");
    }

    @Test
    void existingStoreKeepsItsCurrentRules() {
        assertThat(bookingPolicyService.current()).usingRecursiveComparison()
                .ignoringFields("updatedAt", "updatedBy").isEqualTo(BookingPolicies.existingStore());
    }

    @Test
    void earliestDateFollowsTheStore() {
        change(form -> form.setOnlineMinDaysAhead(10));
        User customer = testData.customer();
        PetResponse dog = testData.dog(customer);

        assertThat(bookingPolicyService.earliestOnlineDate()).isEqualTo(LocalDate.now().plusDays(10));
        assertThatThrownBy(() -> appointmentService.book(
                bookingRequest(dog.getId(), LocalDate.now().plusDays(9), NOON), customer.getUsername()))
                .isInstanceOf(AppointmentException.class).hasMessageContaining("十日內");
    }

    @Test
    void newPetCanChooseServicesWhenTheStoreAllowsIt() {
        change(form -> form.setFirstVisitAssessment(false));
        User customer = testData.customer();
        PetResponse cat = testData.cat(customer);
        AppointmentRequest request = bookingRequest(cat.getId(), testData.openFutureDate(), NOON);

        assertThat(appointmentQueryService.firstVisitStatus(customer.getUsername(), cat.getId())).containsEntry("firstVisit", false);
        assertThatThrownBy(() -> appointmentService.book(request, customer.getUsername()))
                .isInstanceOf(AppointmentException.class).hasMessageContaining("請至少選擇一項");

        request.setSelectedItems(List.of("CAT013"));
        AppointmentResponse booked = appointmentService.book(request, customer.getUsername());
        assertThat(booked.isFirstVisitAssessment()).isFalse();
        assertThat(booked.getTotalAmount()).isPositive();
    }

    @Test
    void memberPaysDepositAfterNoShowUntilTheRecordIsCleared() {
        change(form -> {
            form.setDepositPerPet(0);
            form.setDepositLargeDogFirstVisit(0);
            form.setDepositAfterNoShow(500);
        });
        User customer = testData.customer();
        PetResponse dog = testData.largeDog(customer);
        User staff = testData.staff();

        AppointmentResponse first = book(customer, dog);
        assertThat(first.getStatus()).isEqualTo(AppointmentStatus.PENDING_CONFIRM);
        CancelAppointmentRequest cancel = new CancelAppointmentRequest();
        cancel.setNoShow(true);
        appointmentService.cancel(first.getId(), cancel, staff.getUsername());
        assertThat(appointmentQueryService.countNoShows(customer.getId())).isEqualTo(1);

        LocalDate nextDate = testData.openFutureDate();
        assertThat(bookingDepositService.preview(customer.getUsername(), dog.getId(), nextDate).amount()).isEqualTo(500);
        AppointmentResponse second = book(customer, dog);
        assertThat(second.getStatus()).isEqualTo(AppointmentStatus.AWAITING_DEPOSIT);
        assertThat(second.getDepositShare()).isEqualTo(500);
        appointmentService.cancel(second.getId(), new CancelAppointmentRequest(), staff.getUsername());

        assertThat(appointmentService.clearNoShows(customer.getId())).isEqualTo(1);
        assertThat(book(customer, dog).getDepositShare()).isZero();
    }

    @Test
    void customerCannotMarkNoShowAndStoreCauseIsNotNoShow() {
        User customer = testData.customer();
        AppointmentResponse booked = book(customer, testData.dog(customer));
        CancelAppointmentRequest cancel = new CancelAppointmentRequest();
        cancel.setNoShow(true);
        cancel.setStoreCause(true);

        assertThatThrownBy(() -> appointmentService.cancel(booked.getId(), cancel, testData.staff().getUsername()))
                .isInstanceOf(AppointmentException.class).hasMessageContaining("不能標記為顧客未到");
        appointmentService.cancel(booked.getId(), cancel, customer.getUsername());
        assertThat(appointmentRepository.findById(booked.getId()).orElseThrow().isNoShow()).isFalse();
    }

    @Test
    void noDepositRuleMeansNoDepositAndNoExemptionMessage() {
        change(form -> {
            form.setDepositPerPet(0);
            form.setDepositLargeDogFirstVisit(0);
        });
        User customer = testData.customer();
        PetResponse dog = testData.largeDog(customer);

        assertThat(book(customer, dog).getDepositShare()).isZero();
        assertThat(bookingDepositService.preview(customer.getUsername(), dog.getId(), testData.openFutureDate()))
                .matches(p -> p.amount() == 0 && !p.exempt() && p.reason() == null);
    }

    @Test
    void paidDepositCanBeRescheduledAsManyTimesAsTheStoreAllows() {
        User customer = testData.customer();
        User staff = testData.staff();
        AppointmentResponse booked = book(customer, testData.largeDog(customer));
        bookingDepositService.recordAndConfirm(customer.getId(), booked.getDate(), "12345", null, "店員");
        change(form -> form.setMaxReschedules(null));
        for (int i = 0; i < 3; i++) {
            appointmentService.reschedule(booked.getId(), testData.openFutureDate(), NOON, staff.getUsername());
        }

        change(form -> form.setMaxReschedules(3));
        assertThatThrownBy(() -> appointmentService.reschedule(booked.getId(), testData.openFutureDate(), NOON, staff.getUsername()))
                .isInstanceOf(AppointmentException.class).hasMessageContaining("最多改期 3 次");
    }

    @Test
    void changingTheSizeBoundaryReclassifiesExistingPets() {
        User customer = testData.customer();
        PetResponse dog = testData.dog(customer);
        PetResponse cat = testData.cat(customer);
        assertThat(dog.getSizeCategory()).isEqualTo(PetSizeCategory.SMALL_DOG);

        change(form -> {
            form.setLargeDogFromKg(10.0);
            form.setLargeCatFromKg(4.5);
        });
        assertThat(petRepository.findById(dog.getId()).orElseThrow().getSizeCategory()).isEqualTo(PetSizeCategory.LARGE_DOG);
        assertThat(petRepository.findById(cat.getId()).orElseThrow().getSizeCategory()).isEqualTo(PetSizeCategory.SMALL_CAT);
        assertThat(petService.updateWeight(cat.getId(), 4.5).getSizeCategory()).isEqualTo(PetSizeCategory.LARGE_CAT);
    }

    @Test
    void refundHoursMustBeInOrder() {
        BookingPolicyRequest form = BookingPolicyRequest.from(BookingPolicies.existingStore());
        form.setPartialRefundHours(96);

        assertThatThrownBy(() -> bookingPolicyService.update(form, "test")).isInstanceOf(BusinessException.class);
    }

    @Test
    void storeWithoutSettingsCollectsNoDeposit() {
        bookingPolicyRepository.deleteAll();

        BookingPolicy policy = bookingPolicyService.current();
        assertThat(policy.isDepositEnabled()).isFalse();
        assertThat(policy.isLateCancelChargeEnabled()).isFalse();
        assertThat(policy.isFirstVisitAssessment()).isFalse();
    }

    private void change(Consumer<BookingPolicyRequest> edit) {
        BookingPolicyRequest form = BookingPolicyRequest.from(bookingPolicyService.current());
        edit.accept(form);
        bookingPolicyService.update(form, "test");
    }

    private AppointmentResponse book(User customer, PetResponse pet) {
        return appointmentService.book(bookingRequest(pet.getId(), testData.openFutureDate(), NOON), customer.getUsername());
    }
}
