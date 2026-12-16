package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetSizeCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.SizeThresholds;

import java.util.Map;

/**
 * 貓咪服務項目的洗／吹積分分類依毛孩體重決定大貓或小貓。
 * 服務項目種子資料是依毛長掛分類（單層、雙層毛＝小貓，長毛＝大貓），
 * 但店家的大小貓是看體重，所以開單時要依這隻貓的體重換成正確的分類與積分。
 */
public final class CatSizeCategories {

    /** 換分類後的積分分類與積分。 */
    public record Adjusted(PerformanceCategory category, double points) {
    }

    private static final Map<PerformanceCategory, PerformanceCategory> TO_SMALL = Map.of(
            PerformanceCategory.BATH_CAT_L, PerformanceCategory.BATH_CAT_S,
            PerformanceCategory.BLOW_CAT_L, PerformanceCategory.BLOW_CAT_S);
    private static final Map<PerformanceCategory, PerformanceCategory> TO_LARGE = Map.of(
            PerformanceCategory.BATH_CAT_S, PerformanceCategory.BATH_CAT_L,
            PerformanceCategory.BLOW_CAT_S, PerformanceCategory.BLOW_CAT_L);

    private CatSizeCategories() {
    }

    /**
     * 依貓咪體重換成大貓／小貓的分類；換了分類時積分改用新分類的預設積分。
     * 不是貓、找不到毛孩或沒填體重時維持項目原本的設定。
     */
    public static Adjusted adjust(PerformanceCategory category, double points, Pet pet,
                                  SizeThresholds sizes) {
        if (category == null || pet == null || pet.getPetType() != PetType.CAT
                || pet.getWeight() == null || pet.getWeight() <= 0) {
            return new Adjusted(category, points);
        }
        PetSizeCategory size = sizes.categoryOf(PetType.CAT, pet.getWeight());
        Map<PerformanceCategory, PerformanceCategory> mapping = size == PetSizeCategory.LARGE_CAT ? TO_LARGE : TO_SMALL;
        PerformanceCategory adjusted = mapping.get(category);
        return adjusted == null ? new Adjusted(category, points) : new Adjusted(adjusted, adjusted.getDefaultPoints());
    }
}
