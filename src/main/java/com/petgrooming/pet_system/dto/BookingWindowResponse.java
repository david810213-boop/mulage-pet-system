package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** LIFF 預約頁進入時讀取的規則：是否開放、最早可預約日期、預約須知。 */
public record BookingWindowResponse(
        @Schema(description = "線上可以預約的最早日期") LocalDate earliestDate,
        @Schema(description = "店家是否開放線上預約") boolean onlineBookingEnabled,
        @Schema(description = "暫停開放時的公告；開放中是空字串") String closedMessage,
        @Schema(description = "選了太近的日期時的提示") String tooEarlyMessage,
        @Schema(description = "日期欄位下方的說明") String dateHint,
        @Schema(description = "週六、週日只能選完整套餐") boolean weekendPackagesOnly,
        @Schema(description = "送出後幾小時內要付清訂金") int depositPaymentHours,
        @Schema(description = "體重欄位旁的體型說明") String petSizeHint,
        @Schema(description = "預約須知的標題") String noticeTitle,
        @Schema(description = "預約須知內容") List<NoticeSection> notice) {
}
