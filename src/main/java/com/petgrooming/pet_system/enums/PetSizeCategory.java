package com.petgrooming.pet_system.enums;

import lombok.Getter;

/**
 * 寵物體型分類（影響浴吹積分與服務項目自動選擇）。幾公斤算大型由店家設定，見 SizeThresholds。
 */
@Getter
public enum PetSizeCategory {
    SMALL_DOG("小型犬", PerformanceCategory.BATH_SMALL, PerformanceCategory.BLOW_SMALL, "BATH_S", "BLOW_S"),
    LARGE_DOG("大型犬", PerformanceCategory.BATH_LARGE, PerformanceCategory.BLOW_LARGE, "BATH_L", "BLOW_L"),
    SMALL_CAT("小貓", PerformanceCategory.BATH_CAT_S, PerformanceCategory.BLOW_CAT_S, "BATH_CS", "BLOW_CS"),
    LARGE_CAT("大貓", PerformanceCategory.BATH_CAT_L, PerformanceCategory.BLOW_CAT_L, "BATH_CL", "BLOW_CL"),
    OTHER("其他", null, null, null, null);

    private final String label;
    private final PerformanceCategory bathCategory; // 對應的洗澡績效大項
    private final PerformanceCategory blowCategory; // 對應的吹毛績效大項
    private final String bathItemCode; // 對應的洗澡 itemCode
    private final String blowItemCode; // 對應的吹毛 itemCode

    PetSizeCategory(String label, PerformanceCategory bathCategory,
            PerformanceCategory blowCategory,
            String bathItemCode, String blowItemCode) {
        this.label = label;
        this.bathCategory = bathCategory;
        this.blowCategory = blowCategory;
        this.bathItemCode = bathItemCode;
        this.blowItemCode = blowItemCode;
    }
}
