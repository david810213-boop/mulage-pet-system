package com.petgrooming.pet_system.enums;

import lombok.Getter;

/** 店家可以上傳的品牌圖片。 */
@Getter
public enum StoreImageKind {

    LOGO("Logo"),
    ICON("圖示");

    private final String label;

    StoreImageKind(String label) {
        this.label = label;
    }
}
