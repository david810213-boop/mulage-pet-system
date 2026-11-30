package com.petgrooming.pet_system.service;

import static com.petgrooming.pet_system.support.TestData.bookingRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.exception.AppointmentException;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 後台暫停顧客線上預約時，顧客自己預約會被擋下；店員代客預約照常。
 */
class OnlineBookingSwitchTest extends IntegrationTestBase {

    @Autowired private OnlineBookingService onlineBookingService;
    @Autowired private AppointmentService appointmentService;
    @Autowired private TestData testData;

    @AfterEach
    void reopen() {
        // 其他測試以顧客身分預約，測完一定要恢復開放
        onlineBookingService.setEnabled(true, "test");
    }

    @Test
    void closedOnlineBookingRejectsCustomerButNotStaff() {
        User owner = testData.customer();
        PetResponse dog = testData.dog(owner);
        PetResponse cat = testData.cat(owner);
        LocalDate day = testData.openFutureDate();

        onlineBookingService.setEnabled(false, "admin");
        assertThat(onlineBookingService.isEnabled()).isFalse();

        assertThatThrownBy(() -> appointmentService.book(bookingRequest(dog.getId(), day, LocalTime.NOON),
                owner.getUsername()))
                .isInstanceOf(AppointmentException.class)
                .hasMessage(OnlineBookingService.CLOSED_MESSAGE);
        assertThat(appointmentService.book(bookingRequest(cat.getId(), day, LocalTime.of(14, 0)),
                owner.getUsername(), true).getId()).isNotNull();

        onlineBookingService.setEnabled(true, "admin");
        assertThat(appointmentService.book(bookingRequest(dog.getId(), day, LocalTime.NOON),
                owner.getUsername()).getId()).isNotNull();
    }
}
