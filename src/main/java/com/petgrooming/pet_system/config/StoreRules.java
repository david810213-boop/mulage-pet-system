package com.petgrooming.pet_system.config;

/**
 * 店家規定的營運數值。數值來自店家要求，調整前先跟店家確認；
 * 同一個數值在多處使用時一律引用這裡，避免只改到其中一處。
 * 預約、訂金與取消的數值由店家在後台設定，見 BookingPolicy。
 */
public final class StoreRules {

    private StoreRules() {
    }

    /** 錢包餘額低於此值時，結帳預覽與後台會提醒店員。後台錢包頁的模板也寫了同一個數值。 */
    public static final int WALLET_LOW_BALANCE_THRESHOLD = 2000;

    /** 零售商品庫存小於等於此值視為低庫存。首頁模板也寫了同一個數值。 */
    public static final int LOW_STOCK_THRESHOLD = 5;

    /** 貓咪服務促銷打折後，捨去到這個金額的倍數（減少找零）。 */
    public static final int TAIL_ROUNDING_UNIT = 50;

    /** 簽名圖片 data URL 的最短長度，太短代表只點了一下或沒簽。 */
    public static final int MIN_SIGNATURE_LENGTH = 1000;

    /** 簽名圖片 data URL 的最長長度（約 750 KB 的圖片），正常簽名遠小於這個大小。 */
    public static final int MAX_SIGNATURE_LENGTH = 1_000_000;

    /** 零售商品一次最多加購的件數，每件會建立一筆明細。 */
    public static final int MAX_RETAIL_QUANTITY = 99;

    /** 每位會員同時最多幾筆待審核的儲值申請。 */
    public static final int MAX_PENDING_TOP_UPS = 5;
}
