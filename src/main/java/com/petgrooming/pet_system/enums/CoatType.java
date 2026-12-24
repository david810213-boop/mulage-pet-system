package com.petgrooming.pet_system.enums;

import lombok.Getter;

/**
 * 寵物毛髮長度（影響服務項目推薦與美容時長估算）
 */
@Getter
public enum CoatType {
    SHORT ("短毛"),
    LONG  ("長毛"),
    MEDIUM("中長毛"),
    UNDEFINED("未定義");

    private final String label;

    CoatType(String label) {
        this.label = label;
    }

    /** 捲毛犬種的短毛、長毛叫短捲毛、長捲毛；其他情況就是一般的名稱。 */
    public String labelFor(boolean curly) {
        if (!curly) {
            return label;
        }
        return switch (this) {
            case SHORT -> "短捲毛";
            case LONG -> "長捲毛";
            default -> label;
        };
    }
}
