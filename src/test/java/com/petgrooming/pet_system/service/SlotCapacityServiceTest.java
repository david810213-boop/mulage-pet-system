package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.exception.AppointmentException;
import com.petgrooming.pet_system.support.Concurrently;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlotCapacityServiceTest extends IntegrationTestBase {

    private static final LocalTime TEN_AM = LocalTime.of(10, 0);

    @Autowired
    private SlotCapacityService slotCapacityService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private DefaultSlotCapacityTemplateService defaultSlotCapacityTemplateService;

    @Autowired
    private AppointmentQueryService appointmentQueryService;

    @Autowired
    private TestData testData;

    @Test
    void reserveCountsUpToCapacityThenRejects() {
        LocalDate date = TestData.uniqueFutureDate();
        slotCapacityService.setCapacity(date, TEN_AM, 2);

        slotCapacityService.reserve(date, TEN_AM);
        slotCapacityService.reserve(date, TEN_AM);

        assertThatThrownBy(() -> slotCapacityService.reserve(date, TEN_AM))
                .isInstanceOf(AppointmentException.class)
                .hasMessageContaining("額滿");
        assertThat(slotCapacityService.bookedCount(date, TEN_AM)).isEqualTo(2);
    }

    @Test
    void reserveWithoutSlotRowIsRejected() {
        LocalDate date = TestData.uniqueFutureDate();

        assertThatThrownBy(() -> slotCapacityService.reserve(date, TEN_AM))
                .isInstanceOf(AppointmentException.class);
    }

    @Test
    void releaseFreesSeatButNeverGoesNegative() {
        LocalDate date = TestData.uniqueFutureDate();
        slotCapacityService.setCapacity(date, TEN_AM, 1);
        slotCapacityService.reserve(date, TEN_AM);

        slotCapacityService.release(date, TEN_AM);
        slotCapacityService.release(date, TEN_AM);

        assertThat(slotCapacityService.bookedCount(date, TEN_AM)).isZero();
    }

    @Test
    void concurrentReservationsNeverExceedCapacity() throws Exception {
        LocalDate date = TestData.uniqueFutureDate();
        int capacity = 3;
        slotCapacityService.setCapacity(date, TEN_AM, capacity);

        Concurrently.Result result = Concurrently.run(10, () -> slotCapacityService.reserve(date, TEN_AM));

        assertThat(result.succeeded()).isEqualTo(capacity);
        assertThat(result.failures()).allMatch(AppointmentException.class::isInstance);
        assertThat(slotCapacityService.bookedCount(date, TEN_AM)).isEqualTo(capacity);
    }

    /**
     * 模擬預約流程：同一個交易內先讀取時段（檢查限定物種），再扣名額。
     * 時段已在交易內被讀取過時，鎖定查詢仍必須拿到最新的已預約數。
     */
    @Test
    void concurrentReservationsAfterReadingSlotInSameTransactionNeverExceedCapacity() throws Exception {
        LocalDate date = TestData.uniqueFutureDate();
        int capacity = 3;
        slotCapacityService.setCapacity(date, TEN_AM, capacity);

        Concurrently.Result result = Concurrently.run(10, () -> transactionTemplate.executeWithoutResult(status -> {
            slotCapacityService.getAllowedPetType(date, TEN_AM);
            slotCapacityService.reserve(date, TEN_AM);
        }));

        assertThat(result.succeeded()).isEqualTo(capacity);
        assertThat(slotCapacityService.bookedCount(date, TEN_AM)).isEqualTo(capacity);
    }

    /** 同一交易內對同一時段先後扣兩個名額（例如一次預約兩隻毛孩），兩次都必須計入。 */
    @Test
    void twoReservationsInOneTransactionBothCount() {
        LocalDate date = TestData.uniqueFutureDate();
        slotCapacityService.setCapacity(date, TEN_AM, 2);

        transactionTemplate.executeWithoutResult(status -> {
            slotCapacityService.reserve(date, TEN_AM);
            slotCapacityService.reserve(date, TEN_AM);
        });

        assertThat(slotCapacityService.bookedCount(date, TEN_AM)).isEqualTo(2);
        assertThatThrownBy(() -> slotCapacityService.reserve(date, TEN_AM))
                .isInstanceOf(AppointmentException.class);
    }

    /** 範本限定貓的時段，店家把某一天改成「不限制」後要以那一天的設定為準，不能又變回範本的限定貓。 */
    @Test
    void dayOverrideToNoLimitIsNotReplacedByTemplate() {
        LocalTime time = LocalTime.of(16, 30);
        int templateCapacity = defaultSlotCapacityTemplateService.getCapacity(time);
        PetType templatePet = defaultSlotCapacityTemplateService.getAllowedPetType(time);
        defaultSlotCapacityTemplateService.setCapacity(time, 2, PetType.CAT);
        try {
            LocalDate date = testData.openFutureDate();
            assertThat(slotCapacityService.getAllowedPetType(date, time)).isEqualTo(PetType.CAT);

            slotCapacityService.setCapacity(date, time, 2, null);

            assertThat(slotCapacityService.getAllowedPetType(date, time)).isNull();
            assertThat(appointmentQueryService.getAvailableSlots(date, PetType.DOG))
                    .filteredOn(s -> s.getStartTime().equals(time))
                    .singleElement()
                    .satisfies(s -> {
                        assertThat(s.getAllowedPetType()).isNull();
                        assertThat(s.isAvailable()).isTrue();
                    });
        } finally {
            defaultSlotCapacityTemplateService.setCapacity(time, templateCapacity, templatePet);
        }
    }
}
