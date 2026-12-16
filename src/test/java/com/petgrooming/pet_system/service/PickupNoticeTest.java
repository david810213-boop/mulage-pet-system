package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.NotificationType;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

class PickupNoticeTest {

    private static final LocalTime LAST_PICKUP = LocalTime.of(19, 30);
    private static final int PICKUP_HOURS = 2;

    @Test
    void twoHoursWhenStillBeforeLastPickup() {
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(14, 0), LAST_PICKUP, PICKUP_HOURS)).isEqualTo("2 小時內");
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(17, 30), LAST_PICKUP, PICKUP_HOURS)).isEqualTo("2 小時內");
    }

    @Test
    void lastPickupTimeWhenTwoHoursWouldPassClosing() {
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(17, 31), LAST_PICKUP, PICKUP_HOURS)).isEqualTo("今天 19:30 前");
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(18, 55), LAST_PICKUP, PICKUP_HOURS)).isEqualTo("今天 19:30 前");
    }

    @Test
    void asSoonAsPossibleAfterLastPickup() {
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(19, 30), LAST_PICKUP, PICKUP_HOURS)).isEqualTo("收到通知後盡快");
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(23, 10), LAST_PICKUP, PICKUP_HOURS)).isEqualTo("收到通知後盡快");
    }

    @Test
    void hoursFollowStoreSetting() {
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(17, 0), LocalTime.of(18, 0), 1)).isEqualTo("1 小時內");
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(17, 1), LocalTime.of(18, 0), 1)).isEqualTo("今天 18:00 前");
        // 時數加上去跨過午夜時，以最後接回時間為準
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(14, 0), LocalTime.of(18, 0), 12)).isEqualTo("今天 18:00 前");
    }

    @Test
    void textKeepsStoreTemplate() {
        assertThat(MessageRenderer.render(DefaultMessages.text(NotificationType.SERVICE_COMPLETED),
                PickupNotice.values("鍋巴", LocalTime.of(18, 55), LAST_PICKUP, PICKUP_HOURS)))
                .contains("鍋巴的美容服務完成囉")
                .contains("再麻煩家長於 今天 19:30 前")
                .contains("前來接寶貝回家");
    }
}
