package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.PetSizeCategory;
import com.petgrooming.pet_system.enums.PetType;

/** 體型分界：體重達到這個數值（公斤）算大型，未達算小型。影響毛孩檔案顯示的體型與貓咪洗、吹的積分分類。 */
public record SizeThresholds(double largeDogFromKg, double largeCatFromKg) {

    public PetSizeCategory categoryOf(PetType petType, double weight) {
        if (petType == PetType.DOG) {
            return weight < largeDogFromKg ? PetSizeCategory.SMALL_DOG : PetSizeCategory.LARGE_DOG;
        } else if (petType == PetType.CAT) {
            return weight < largeCatFromKg ? PetSizeCategory.SMALL_CAT : PetSizeCategory.LARGE_CAT;
        }
        return PetSizeCategory.OTHER;
    }
}
