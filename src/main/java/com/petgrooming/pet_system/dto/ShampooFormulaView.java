package com.petgrooming.pet_system.dto;

import java.time.LocalDate;

/**
 * 一次服務的洗劑配方（只給員工看）。
 *
 * @param sourceType APPOINTMENT 或 WALKIN，跟消費紀錄的 sourceType 相同
 */
public record ShampooFormulaView(String sourceType, Long recordId, String code, String petName,
                                 LocalDate serviceDate, String formula) {
}
