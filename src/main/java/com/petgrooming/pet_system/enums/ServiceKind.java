package com.petgrooming.pet_system.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 品種價目表裡一項服務的種類，決定積分分類、能不能鎖定成固定組合，以及跟主要服務怎麼搭配。 */
@Getter
@RequiredArgsConstructor
public enum ServiceKind {

    BATH("洗澡"),
    TRIM("洗澡＋剪毛"),
    ADDON("加購");

    /** 小型犬的體重上限（公斤），跟 PetSizeCategory 的分界相同。 */
    private static final double SMALL_DOG_MAX_KG = 16;

    private final String label;

    /** 貓的大小貓分類在開單時才依體重決定（CatSizeCategories），這裡先給小貓。 */
    public PerformanceCategory categoryFor(PetType petType, Double maxKg) {
        return switch (this) {
            case TRIM -> PerformanceCategory.TRIM;
            case ADDON -> PerformanceCategory.OTHER;
            case BATH -> petType == PetType.CAT ? PerformanceCategory.BATH_CAT_S
                    : maxKg != null && maxKg < SMALL_DOG_MAX_KG ? PerformanceCategory.BATH_SMALL
                    : PerformanceCategory.BATH_LARGE;
        };
    }

    public static ServiceKind of(PerformanceCategory category) {
        return switch (category) {
            case TRIM -> TRIM;
            case OTHER -> ADDON;
            default -> BATH;
        };
    }
}
