package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.BookingPolicy;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 訂金與取消的計算規則，金額與時間由店家設定（{@link BookingPolicy}），不碰資料庫，方便單獨測試。
 * 設計取捨見 docs/adr/0009-booking-deposit.md 與 docs/adr/0020-booking-policy.md。
 */
public record DepositPolicy(BookingPolicy policy) {

    /** 取消時的訂金處理結果：退還金額與沒收金額，兩者相加等於取消前保留的訂金。 */
    public record Refund(int refund, int forfeited) {
    }

    /**
     * 一筆預約跟訂金有關的狀況，建立預約時就決定，之後重算不會改變。
     *
     * @param largeFirstVisit 首次體驗的大型犬
     * @param afterNoShow     預約當時會員已經有未到紀錄
     */
    public record Booking(boolean largeFirstVisit, boolean afterNoShow) {
    }

    /**
     * 同一會員同一天各筆有效預約的訂金份額，順序與傳入的相同。首次體驗的大型犬收固定金額；
     * 其他每位在當天有兩位以上、或會員有未到紀錄時收，兩種都符合時取較高的一種。
     *
     * @param exempt 儲值金會員或店員免收：整天都不收訂金
     */
    public List<Integer> shares(List<Booking> bookings, boolean exempt) {
        return bookings.stream().map(b -> exempt ? 0 : share(b, bookings.size())).toList();
    }

    private int share(Booking booking, int count) {
        int share = count >= 2 ? policy.getDepositPerPet() : 0;
        if (booking.largeFirstVisit() && policy.getDepositLargeDogFirstVisit() > 0) {
            share = policy.getDepositLargeDogFirstVisit();
        }
        return booking.afterNoShow() ? Math.max(share, policy.getDepositAfterNoShow()) : share;
    }

    /** 體重未填時無法判斷，視為非大型犬（店員可在後台另外處理）。 */
    public boolean isLargeDog(PetType petType, Double weightKg) {
        return petType == PetType.DOG && weightKg != null && weightKg >= policy.getDepositLargeDogMinKg();
    }

    /**
     * 取消時保留的訂金怎麼處理：達到全額退款門檻退全額、達到部分退款門檻退一部分、更晚不退；
     * 店家因素取消一律全額退還。剛好等於門檻時算在退款較多的一側。
     */
    public Refund refundOnCancel(int credit, LocalDateTime start, LocalDateTime cancelAt, boolean storeCause) {
        if (credit <= 0) {
            return new Refund(0, 0);
        }
        int refund;
        if (storeCause || !cancelAt.plusHours(policy.getFullRefundHours()).isAfter(start)) {
            refund = credit;
        } else if (!cancelAt.plusHours(policy.getPartialRefundHours()).isAfter(start)) {
            refund = credit * policy.getPartialRefundPercent() / 100;
        } else {
            refund = 0;
        }
        return new Refund(refund, credit - refund);
    }

    /** 已付訂金的預約，距離開始還在全額退款門檻內、且改期次數沒用完，才可以改期。 */
    public boolean canRescheduleWithDeposit(LocalDateTime start, LocalDateTime now, int rescheduleCount) {
        return !reschedulesUsedUp(rescheduleCount) && !now.plusHours(policy.getFullRefundHours()).isAfter(start);
    }

    public boolean reschedulesUsedUp(int rescheduleCount) {
        return policy.getMaxReschedules() != null && rescheduleCount >= policy.getMaxReschedules();
    }

    /** 付款期限：從送出起算，但不晚於預約開始（店員代客預約的近期時段）。 */
    public LocalDateTime paymentDueAt(LocalDateTime now, LocalDateTime start) {
        LocalDateTime due = now.plusHours(policy.getDepositPaymentHours());
        return due.isAfter(start) ? start : due;
    }
}
