package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.petgrooming.pet_system.dto.MobilePendingOperatorGroupView;
import com.petgrooming.pet_system.dto.PendingOperatorMatrixResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.PerformanceRecordRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 已到店開單的預約取消後，開單項目與積分要一併刪除，不再出現在待補經手人。 */
class AppointmentCancelOperatorTest extends IntegrationTestBase {

    @Autowired private AppointmentService appointmentService;
    @Autowired private AppointmentCheckInService appointmentCheckInService;
    @Autowired private PendingOperatorMatrixService pendingOperatorMatrixService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private AppointmentItemRepository appointmentItemRepository;
    @Autowired private PerformanceRecordRepository performanceRecordRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private TestData testData;

    @Test
    void cancelRemovesCheckinItemsAndPoints() {
        User staff = testData.staff();
        Appointment a = checkedIn(staff);
        String code = String.format("AP%03d", a.getId());
        assertThat(performanceRecordRepository.findByAppointmentId(a.getId())).isNotEmpty();
        assertThat(matrixCodes()).contains(code);

        appointmentService.cancel(a.getId(), null, staff.getUsername());

        assertThat(appointmentItemRepository.findByAppointmentId(a.getId())).isEmpty();
        assertThat(performanceRecordRepository.findByAppointmentId(a.getId())).isEmpty();
        assertThat(matrixCodes()).doesNotContain(code);
        assertThat(mobileCodes()).doesNotContain(code);
    }

    @Test
    void alreadyCancelledAppointmentsAreLeftOutOfPendingList() {
        // 修正前就取消的預約，開單項目還留在資料庫
        User staff = testData.staff();
        Appointment a = checkedIn(staff);
        a.setStatus(AppointmentStatus.CANCELLED);
        appointmentRepository.save(a);

        String code = String.format("AP%03d", a.getId());
        assertThat(matrixCodes()).doesNotContain(code);
        assertThat(mobileCodes()).doesNotContain(code);
    }

    /** 開單兩個項目：第一項選了經手人（當下計分），第二項稍後補填。 */
    private Appointment checkedIn(User staff) {
        User member = testData.customer();
        var dog = testData.dog(member);
        GroomingItem bath = item();
        GroomingItem trim = item();
        Appointment a = appointmentRepository.save(Appointment.builder()
                .user(member).petName(dog.getName()).petType("DOG")
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.of(11, 0)).endTime(LocalTime.of(13, 0))
                .totalAmount(1600).status(AppointmentStatus.CONFIRMED).build());
        appointmentCheckInService.confirmCheckinOrder(a.getId(),
                List.of(bath.getItemCode(), trim.getItemCode()),
                Arrays.asList(staff.getId(), null), staff.getUsername());
        return appointmentRepository.findById(a.getId()).orElseThrow();
    }

    private List<String> matrixCodes() {
        return pendingOperatorMatrixService.buildAppointmentMatrix().stream()
                .map(PendingOperatorMatrixResponse::getCode).toList();
    }

    private List<String> mobileCodes() {
        return pendingOperatorMatrixService.buildMobileGroups().stream()
                .map(MobilePendingOperatorGroupView::getCode).toList();
    }

    private GroomingItem item() {
        String code = "CX" + UUID.randomUUID().toString().substring(0, 8);
        return groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("取消測試洗澡" + code).price(800.0).points(1.0)
                .performanceCategory(PerformanceCategory.BATH_SMALL)
                .applicablePetType(PetType.DOG).discountEligible(true).build());
    }
}
