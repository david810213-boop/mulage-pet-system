package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.CoatType;

/** 毛長選單的一個選項，label 依品種不同，例如「短捲毛（3 公分以下）」。 */
public record CoatOption(CoatType value, String label) {
}
