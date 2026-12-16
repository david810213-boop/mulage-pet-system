package com.petgrooming.pet_system.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 通知文案可以使用的變數，在文案裡寫成 {key}，發送時換成實際內容。 */
@Getter
@RequiredArgsConstructor
public enum MessageVariable {

    // ── 每一則都能用，內容來自「店家設定」 ──
    STORE_NAME("storeName", "店名", ""),
    ADDRESS("address", "地址", ""),
    PHONE("phone", "電話", ""),
    OPENING_TIME("openingTime", "開始營業", ""),
    CLOSING_TIME("closingTime", "打烊", ""),
    LAST_PICKUP_TIME("lastPickupTime", "最後接回時間", ""),
    PICKUP_HOURS("pickupHours", "完成後幾小時內接回", ""),

    // ── 依通知種類 ──
    PET_NAME("petName", "毛孩名字", "豆豆"),
    DATE("date", "日期（月/日）", "6/1"),
    FULL_DATE("fullDate", "日期（年-月-日）", "2027-06-01"),
    TIME("time", "預約時間", "12:00"),
    /** 店家關掉前一天提醒時是空白，不能再承諾會提醒。 */
    REMINDER_NOTICE("reminderNotice", "前一天會提醒的說明", ""),
    CANCEL_CAUSE("cancelCause", "因店家因素（不是時空白）", "因店家因素"),
    PICKUP_DEADLINE("pickupDeadline", "接回期限", ""),
    DEPOSIT_AMOUNT("depositAmount", "訂金金額", "500"),
    DEPOSIT_DUE("depositDue", "付款期限", "5/31 18:30"),
    REJECT_REASON("rejectReason", "：未通過原因（沒填時空白）", "：查無此筆匯款");

    private final String key;
    private final String label;
    /** 預覽用的內容；空白的由 MessageTemplateService 依目前設定帶入。 */
    private final String sample;

    public String getPlaceholder() {
        return "{" + key + "}";
    }
}
