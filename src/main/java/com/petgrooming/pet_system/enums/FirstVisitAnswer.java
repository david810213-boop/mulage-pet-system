package com.petgrooming.pet_system.enums;

/** 核對時店員對「這隻毛孩是第一次來店嗎？」的回答。 */
public enum FirstVisitAnswer {
    /** 第一次來店，結帳套用首次體驗優惠。 */
    FIRST_VISIT,
    /** 系統上線前就來過（紙本客戶），不套用，並記在毛孩檔案。 */
    VISITED_BEFORE
}
