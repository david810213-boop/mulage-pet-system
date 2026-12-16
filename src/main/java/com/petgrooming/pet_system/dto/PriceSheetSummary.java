package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.PetType;
import java.util.List;

/** 品種價目表清單的一列。 */
public record PriceSheetSummary(Long id, PetType petType, String name, boolean allBreeds, List<String> breeds,
                                List<String> services, long priceCount) {
}
