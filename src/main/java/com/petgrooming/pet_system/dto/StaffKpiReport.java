package com.petgrooming.pet_system.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/** 員工 KPI 報表：代客預約依操作（建立）日期、初體驗與零售依結帳日期統計。 */
public record StaffKpiReport(
        LocalDate from,
        LocalDate to,
        List<StaffRow> staff,
        List<BookingLine> bookings,
        List<FirstVisitLine> firstVisits) {

    /** staffId 為 null＝系統沒有記到是誰。 */
    public record StaffRow(Long staffId, String staffName, Bookings bookings,
                           Ticket firstVisit, Ticket firstVisitDog, Ticket firstVisitCat,
                           int retailQuantity, int retailRevenue) {
    }

    /** 代客預約筆數：建立就算一筆（total，含已取消），另外列出目前的結果；open 是還沒結帳也沒取消。 */
    public record Bookings(int paid, int open, int cancelled) {

        public int total() {
            return paid + open + cancelled;
        }
    }

    /** 初體驗筆數與純服務金額。 */
    public record Ticket(int count, int total) {

        /** 客單價（四捨五入到元）；沒有單時為 null，不要當成 0 元。 */
        public Integer average() {
            return count == 0 ? null : (int) Math.round(total / (double) count);
        }
    }

    public record BookingLine(String code, Long staffId, String staffName, LocalDateTime bookedAt, LocalDate date,
                              LocalTime startTime, String memberName, String petName, String result) {
    }

    /** serviceAmount：折扣後實收扣掉零售商品。 */
    public record FirstVisitLine(String code, Long staffId, String staffName, LocalDateTime paidAt,
                                 String memberName, String petName, String petType, int serviceAmount) {
    }
}
