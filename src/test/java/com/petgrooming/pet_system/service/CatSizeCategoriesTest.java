package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Pet;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CatSizeCategoriesTest {

    @Test
    void heavyCatOnSmallCatItemBecomesLargeCat() {
        var bath = CatSizeCategories.adjust(PerformanceCategory.BATH_CAT_S, 20.0, cat(7.0));
        var blow = CatSizeCategories.adjust(PerformanceCategory.BLOW_CAT_S, 20.0, cat(7.0));

        assertThat(bath.category()).isEqualTo(PerformanceCategory.BATH_CAT_L);
        assertThat(bath.points()).isEqualTo(PerformanceCategory.BATH_CAT_L.getDefaultPoints());
        assertThat(blow.category()).isEqualTo(PerformanceCategory.BLOW_CAT_L);
    }

    @Test
    void lightCatOnLargeCatItemBecomesSmallCat() {
        var bath = CatSizeCategories.adjust(PerformanceCategory.BATH_CAT_L, 30.0, cat(4.0));
        var blow = CatSizeCategories.adjust(PerformanceCategory.BLOW_CAT_L, 30.0, cat(4.0));

        assertThat(bath.category()).isEqualTo(PerformanceCategory.BATH_CAT_S);
        assertThat(bath.points()).isEqualTo(PerformanceCategory.BATH_CAT_S.getDefaultPoints());
        assertThat(blow.category()).isEqualTo(PerformanceCategory.BLOW_CAT_S);
    }

    @Test
    void largeCatStartsAt5Point9Kg() {
        assertThat(CatSizeCategories.adjust(PerformanceCategory.BATH_CAT_S, 20.0, cat(5.9)).category())
                .isEqualTo(PerformanceCategory.BATH_CAT_L);
        assertThat(CatSizeCategories.adjust(PerformanceCategory.BATH_CAT_L, 30.0, cat(5.8)).category())
                .isEqualTo(PerformanceCategory.BATH_CAT_S);
    }

    @Test
    void matchingSizeKeepsConfiguredPoints() {
        var bath = CatSizeCategories.adjust(PerformanceCategory.BATH_CAT_S, 25.0, cat(4.0));

        assertThat(bath.category()).isEqualTo(PerformanceCategory.BATH_CAT_S);
        assertThat(bath.points()).isEqualTo(25.0);
    }

    @Test
    void unknownWeightOrOtherCategoriesAreUnchanged() {
        assertThat(CatSizeCategories.adjust(PerformanceCategory.BATH_CAT_S, 20.0, cat(null)).category())
                .isEqualTo(PerformanceCategory.BATH_CAT_S);
        assertThat(CatSizeCategories.adjust(PerformanceCategory.BATH_CAT_S, 20.0, null).category())
                .isEqualTo(PerformanceCategory.BATH_CAT_S);
        assertThat(CatSizeCategories.adjust(PerformanceCategory.BASIC, 10.0, cat(7.0)).category())
                .isEqualTo(PerformanceCategory.BASIC);
    }

    private static Pet cat(Double weight) {
        Pet pet = new Pet();
        pet.setPetType(PetType.CAT);
        pet.setWeight(weight);
        return pet;
    }
}
