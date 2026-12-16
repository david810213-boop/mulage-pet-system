package com.petgrooming.pet_system.enums;

import java.util.EnumSet;
import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 優惠適用哪些服務項目。零售商品與自訂金額的項目都不適用任何優惠。 */
@Getter
@RequiredArgsConstructor
public enum DiscountScope {

    BATH("洗澡"),
    BATH_AND_CARE("洗澡與依體型的調理加購"),
    MAIN("洗澡、洗澡＋剪毛"),
    ALL("全部服務項目");

    private static final Set<PerformanceCategory> DOG_BATH =
            EnumSet.of(PerformanceCategory.BATH_SMALL, PerformanceCategory.BATH_LARGE);
    private static final Set<PerformanceCategory> CAT_BATH =
            EnumSet.of(PerformanceCategory.BATH_CAT_S, PerformanceCategory.BATH_CAT_L);

    private final String label;

    /**
     * 用積分分類判斷能不能適用。
     *
     * @param petType   優惠限定的物種；null 是狗貓都可以
     * @param tierAddon 依體型的加購：分類分不出它跟單項加購（同樣是 OTHER）的差別，所以另外傳
     */
    public boolean covers(PetType petType, PerformanceCategory category, boolean tierAddon) {
        return switch (this) {
            case ALL -> true;
            case BATH -> isBath(petType, category);
            case BATH_AND_CARE -> tierAddon ? category != PerformanceCategory.TRIM : isBath(petType, category);
            case MAIN -> isBath(petType, category) || (category == PerformanceCategory.TRIM && !tierAddon);
        };
    }

    /** 涵蓋的積分分類；ALL 不看分類，所以是空的。 */
    public Set<PerformanceCategory> categories(PetType petType) {
        Set<PerformanceCategory> categories = EnumSet.noneOf(PerformanceCategory.class);
        if (this == ALL) {
            return categories;
        }
        if (petType != PetType.CAT) {
            categories.addAll(DOG_BATH);
        }
        if (petType != PetType.DOG) {
            categories.addAll(CAT_BATH);
        }
        if (this == MAIN) {
            categories.add(PerformanceCategory.TRIM);
        }
        return categories;
    }

    private static boolean isBath(PetType petType, PerformanceCategory category) {
        return (petType != PetType.CAT && DOG_BATH.contains(category))
                || (petType != PetType.DOG && CAT_BATH.contains(category));
    }
}
