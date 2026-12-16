package com.petgrooming.pet_system.config;

import java.time.LocalTime;

/**
 * 時段格線的長度，以及店家還沒填「店家設定」之前的營業時間。
 * 實際的營業時間一律讀 StoreProfileService.current()，不要直接引用這裡的預設值。
 *
 * ⚠️ 營業時間只決定「系統會產生哪些時段格線」（例如每 30 分鐘一格），
 * 不是「每個時段可以接幾組」——那是 DefaultSlotCapacityTemplate 資料表的事。
 */
public final class BusinessHours {

    private BusinessHours() {
        // 純常數類別，不需要實例化
    }

    public static final LocalTime DEFAULT_OPENING = LocalTime.of(11, 0);

    /** 最後一個時段格線的終點，不代表最後一組收客時間。 */
    public static final LocalTime DEFAULT_CLOSING = LocalTime.of(19, 0);

    public static final LocalTime DEFAULT_LAST_PICKUP = LocalTime.of(19, 30);

    /** 美容完成後，請家長幾小時內接回。 */
    public static final int DEFAULT_PICKUP_HOURS = 2;

    /**
     * 每個時段格線的長度（分鐘）。30 分鐘一格，讓店家可以用「預設時段容量範本」
     * 對每個 30 分鐘區間分別設定可接組數。
     */
    public static final int SLOT_MINUTES = 30;
}
