package com.petgrooming.pet_system.enums;

import lombok.Getter;

/**
 * 系統會自動發的 LINE 通知。每一種的開關與收件對象由管理員在「LINE 通知設定」調整
 * （NotificationSetting），還沒調整過的用這裡的預設值。
 */
@Getter
public enum NotificationType {

    // ── 發給顧客：對象固定是該筆預約或現場單的會員 ──
    BOOKING_CONFIRMED("預約已確認", "店家確認預約、訂金確認入帳，或當天預約成立時", true, false),
    TOMORROW_REMINDER("前一天提醒", "每天 19:00 提醒隔天有預約的顧客", true, false),
    RESCHEDULED("預約改期", "店員改期後通知新的日期與時間", true, false),
    STORE_CANCELLED("店家取消預約", "店員取消還沒到時間的預約時", true, false),
    SERVICE_COMPLETED("美容完成，請來接", "店員按「結束服務」時（預約與有綁會員的現場單）", false, false),
    DEPOSIT_REQUESTED("待付訂金與付款期限", "需要訂金的預約送出時", true, true),
    DEPOSIT_REJECTED("訂金核對未通過", "店員駁回訂金匯款時", true, true),
    DEPOSIT_EXPIRED("逾期未付訂金，預約已取消", "超過付款期限自動取消時", true, true),

    // ── 發給店內 ──
    STAFF_NEW_BOOKING("新預約", "有新的預約成立時（含代客預約）", NotificationRecipientMode.ADMINS),
    STAFF_CUSTOMER_CANCELLED("顧客取消預約", "顧客在 LINE 自行取消時", NotificationRecipientMode.ADMINS),
    STAFF_TOP_UP_SUBMITTED("儲值申請待審核", "顧客在 LINE 送出轉帳儲值申請時", NotificationRecipientMode.ADMINS),
    STAFF_DEPOSIT_SUBMITTED("訂金待核帳", "顧客回報訂金匯款後五碼時", NotificationRecipientMode.ALL_STAFF),
    STAFF_DEPOSIT_EXPIRED("逾期未付訂金，已自動取消", "超過付款期限自動取消時", NotificationRecipientMode.ALL_STAFF),
    STAFF_PHOTO_WITHDRAWN("撤回照片分享同意", "簽過同意的顧客改成不同意時，提醒刪除已分享的照片",
            NotificationRecipientMode.ALL_STAFF),
    STAFF_LOW_STOCK("店用洗劑庫存不足", "低於安全庫存時通知一次，補貨到安全庫存以上才會重新計算",
            NotificationRecipientMode.ALL_STAFF);

    private final String label;
    private final String description;
    private final boolean defaultEnabled;
    /** 關掉會讓顧客錯過付款期限而被取消預約，所以不開放關閉。 */
    private final boolean locked;
    /** 店內通知的預設對象；顧客通知是 null。 */
    private final NotificationRecipientMode defaultRecipientMode;

    NotificationType(String label, String description, boolean defaultEnabled, boolean locked) {
        this(label, description, defaultEnabled, locked, null);
    }

    NotificationType(String label, String description, NotificationRecipientMode defaultRecipientMode) {
        this(label, description, true, false, defaultRecipientMode);
    }

    NotificationType(String label, String description, boolean defaultEnabled, boolean locked,
                     NotificationRecipientMode defaultRecipientMode) {
        this.label = label;
        this.description = description;
        this.defaultEnabled = defaultEnabled;
        this.locked = locked;
        this.defaultRecipientMode = defaultRecipientMode;
    }

    /** 發給店內員工（可設定對象）；否則是發給顧客。 */
    public boolean isForStaff() {
        return defaultRecipientMode != null;
    }
}
