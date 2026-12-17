package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.BookingPolicy;
import com.petgrooming.pet_system.support.BookingPolicies;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 店家公告《預約須知｜訂金及取消規範》的計算規則（純計算，不需要資料庫）。
 */
class DepositPolicyTest {

    private static final LocalDateTime START = LocalDateTime.of(2099, 1, 10, 12, 0);
    private static final DepositPolicy RULES = new DepositPolicy(BookingPolicies.existingStore());

    @Test
    void singleSmallPetNeedsNoDeposit() {
        assertThat(shares(List.of(false), false)).containsExactly(0);
    }

    @Test
    void multiplePetsPayFiveHundredEach() {
        assertThat(shares(List.of(false, false), false)).containsExactly(500, 500);
        assertThat(shares(List.of(false, false, false, false, false), false))
                .containsExactly(500, 500, 500, 500, 500);
    }

    @Test
    void firstVisitLargeDogPaysOneThousandEvenAlone() {
        assertThat(shares(List.of(true), false)).containsExactly(1000);
    }

    @Test
    void firstVisitLargeDogWithCatIsCountedSeparately() {
        assertThat(shares(List.of(true, false), false)).containsExactly(1000, 500);
    }

    @Test
    void exemptDayPaysNothing() {
        assertThat(shares(List.of(true, false, false), true)).containsExactly(0, 0, 0);
    }

    @Test
    void largeDogStartsAtTwentyThreeKilograms() {
        assertThat(RULES.isLargeDog(PetType.DOG, 23.0)).isTrue();
        assertThat(RULES.isLargeDog(PetType.DOG, 22.9)).isFalse();
        assertThat(RULES.isLargeDog(PetType.DOG, null)).isFalse();
        assertThat(RULES.isLargeDog(PetType.CAT, 30.0)).isFalse();
    }

    @Test
    void refundTiersFollowTheNotice() {
        assertThat(RULES.refundOnCancel(1000, START, START.minusHours(72), false))
                .isEqualTo(new DepositPolicy.Refund(1000, 0));
        assertThat(RULES.refundOnCancel(1000, START, START.minusHours(72).plusMinutes(1), false))
                .isEqualTo(new DepositPolicy.Refund(500, 500));
        assertThat(RULES.refundOnCancel(1000, START, START.minusHours(24), false))
                .isEqualTo(new DepositPolicy.Refund(500, 500));
        assertThat(RULES.refundOnCancel(1000, START, START.minusHours(24).plusMinutes(1), false))
                .isEqualTo(new DepositPolicy.Refund(0, 1000));
        assertThat(RULES.refundOnCancel(1000, START, START.plusHours(1), false))
                .isEqualTo(new DepositPolicy.Refund(0, 1000));
    }

    @Test
    void storeCauseAlwaysRefundsInFull() {
        assertThat(RULES.refundOnCancel(500, START, START.minusHours(1), true))
                .isEqualTo(new DepositPolicy.Refund(500, 0));
    }

    @Test
    void rescheduleAllowedOnceAtLeastSeventyTwoHoursAhead() {
        assertThat(RULES.canRescheduleWithDeposit(START, START.minusHours(72), 0)).isTrue();
        assertThat(RULES.canRescheduleWithDeposit(START, START.minusHours(71), 0)).isFalse();
        assertThat(RULES.canRescheduleWithDeposit(START, START.minusDays(10), 1)).isFalse();
    }

    @Test
    void paymentDueIsTwentyFourHoursButNotAfterStart() {
        LocalDateTime now = START.minusDays(5);
        assertThat(RULES.paymentDueAt(now, START)).isEqualTo(now.plusHours(24));
        assertThat(RULES.paymentDueAt(START.minusHours(3), START)).isEqualTo(START);
    }

    @Test
    void memberWithNoShowRecordPaysForEveryBooking() {
        BookingPolicy policy = new BookingPolicy();
        policy.setDepositAfterNoShow(500);
        DepositPolicy rules = new DepositPolicy(policy);
        DepositPolicy.Booking normal = new DepositPolicy.Booking(false, false);
        DepositPolicy.Booking afterNoShow = new DepositPolicy.Booking(false, true);

        assertThat(rules.shares(List.of(normal, normal), false)).containsExactly(0, 0);
        assertThat(rules.shares(List.of(afterNoShow), false)).containsExactly(500);
        assertThat(rules.shares(List.of(afterNoShow), true)).containsExactly(0);
        policy.setDepositPerPet(800);
        assertThat(rules.shares(List.of(normal, afterNoShow), false)).containsExactly(800, 800);
    }

    @Test
    void largeDogIsCountedLikeOthersWhenTheStoreDoesNotChargeItSeparately() {
        BookingPolicy policy = new BookingPolicy();
        policy.setDepositPerPet(300);
        DepositPolicy rules = new DepositPolicy(policy);
        DepositPolicy.Booking largeDog = new DepositPolicy.Booking(true, false);

        assertThat(rules.shares(List.of(largeDog), false)).containsExactly(0);
        assertThat(rules.shares(List.of(largeDog, largeDog), false)).containsExactly(300, 300);
    }

    @Test
    void rescheduleLimitAndRefundPercentFollowTheStore() {
        BookingPolicy policy = new BookingPolicy();
        policy.setMaxReschedules(null);
        policy.setPartialRefundPercent(30);
        DepositPolicy rules = new DepositPolicy(policy);

        assertThat(rules.canRescheduleWithDeposit(START, START.minusHours(72), 9)).isTrue();
        assertThat(rules.canRescheduleWithDeposit(START, START.minusHours(71), 0)).isFalse();
        assertThat(rules.refundOnCancel(500, START, START.minusHours(30), false)).isEqualTo(new DepositPolicy.Refund(150, 350));
    }

    private static List<Integer> shares(List<Boolean> largeFirstVisit, boolean exempt) {
        return RULES.shares(largeFirstVisit.stream().map(large -> new DepositPolicy.Booking(large, false)).toList(), exempt);
    }
}
