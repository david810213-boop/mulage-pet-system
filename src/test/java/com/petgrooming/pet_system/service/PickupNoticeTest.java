package com.petgrooming.pet_system.service;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

class PickupNoticeTest {

    @Test
    void twoHoursWhenStillBeforeLastPickup() {
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(14, 0))).isEqualTo("2 小時內");
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(17, 30))).isEqualTo("2 小時內");
    }

    @Test
    void lastPickupTimeWhenTwoHoursWouldPassClosing() {
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(17, 31))).isEqualTo("今天 19:30 前");
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(18, 55))).isEqualTo("今天 19:30 前");
    }

    @Test
    void asSoonAsPossibleAfterLastPickup() {
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(19, 30))).isEqualTo("收到通知後盡快");
        assertThat(PickupNotice.deadlinePhrase(LocalTime.of(23, 10))).isEqualTo("收到通知後盡快");
    }

    @Test
    void textKeepsStoreTemplate() {
        assertThat(PickupNotice.text("鍋巴", LocalTime.of(18, 55)))
                .contains("鍋巴的美容服務完成囉")
                .contains("再麻煩家長於 今天 19:30 前")
                .contains("前來接寶貝回家");
    }
}
