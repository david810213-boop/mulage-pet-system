package com.petgrooming.pet_system.service;

import static com.petgrooming.pet_system.support.TestData.bookingRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.exception.AppointmentException;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 同一位會員同一天線上預約，有 17kg 以上中長毛／長毛的狗時，時段要相隔 2 小時；店員代客預約不受限。
 */
class LargeCoatedDogGapTest extends IntegrationTestBase {

    private static final LocalTime NOON = LocalTime.of(12, 0);
    private static final LocalTime ONE_PM = LocalTime.of(13, 0);
    private static final LocalTime TWO_PM = LocalTime.of(14, 0);

    @Autowired private AppointmentService appointmentService;
    @Autowired private PetRepository petRepository;
    @Autowired private TestData testData;

    @Test
    void largeLongCoatDogWithinTwoHoursOfAnotherPetIsRejectedOnline() {
        User owner = testData.customer();
        PetResponse small = testData.dog(owner);
        PetResponse big = shaped(testData.largeDog(owner), 18.0, CoatType.LONG);
        LocalDate day = testData.openFutureDate();

        appointmentService.book(bookingRequest(small.getId(), day, NOON), owner.getUsername());

        assertThatThrownBy(() -> appointmentService.book(bookingRequest(big.getId(), day, ONE_PM), owner.getUsername()))
                .isInstanceOf(AppointmentException.class)
                .hasMessageContaining("間隔 2 小時以上")
                .hasMessageContaining("官方 LINE");
        assertThat(appointmentService.book(bookingRequest(big.getId(), day, TWO_PM), owner.getUsername()).getId())
                .isNotNull();
    }

    @Test
    void existingLargeDogAlsoBlocksAnotherPetCloseBy() {
        User owner = testData.customer();
        PetResponse big = shaped(testData.largeDog(owner), 25.0, CoatType.MEDIUM);
        PetResponse small = testData.dog(owner);
        LocalDate day = testData.openFutureDate();

        appointmentService.book(bookingRequest(big.getId(), day, NOON), owner.getUsername());

        assertThatThrownBy(() -> appointmentService.book(bookingRequest(small.getId(), day, ONE_PM), owner.getUsername()))
                .isInstanceOf(AppointmentException.class);
    }

    @Test
    void shortCoatOrMediumSizeOrStaffAssistedIsNotRestricted() {
        User owner = testData.customer();
        PetResponse a = testData.dog(owner);
        PetResponse bigShort = shaped(testData.largeDog(owner), 25.0, CoatType.SHORT);
        PetResponse sixteenLong = shaped(testData.largeDog(owner), 16.0, CoatType.LONG);
        PetResponse bigLong = shaped(testData.largeDog(owner), 20.0, CoatType.LONG);
        LocalDate day = testData.openFutureDate();

        appointmentService.book(bookingRequest(a.getId(), day, NOON), owner.getUsername());
        appointmentService.book(bookingRequest(bigShort.getId(), day, ONE_PM), owner.getUsername());
        appointmentService.book(bookingRequest(sixteenLong.getId(), day, TWO_PM), owner.getUsername());
        assertThat(appointmentService.book(bookingRequest(bigLong.getId(), day, LocalTime.of(15, 0)), owner.getUsername(), true)
                .getId()).isNotNull();
    }

    private PetResponse shaped(PetResponse pet, double weight, CoatType coat) {
        Pet entity = petRepository.findById(pet.getId()).orElseThrow();
        entity.setWeight(weight);
        entity.setCoatType(coat);
        petRepository.save(entity);
        return pet;
    }
}
