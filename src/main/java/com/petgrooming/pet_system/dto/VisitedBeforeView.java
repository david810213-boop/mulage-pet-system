package com.petgrooming.pet_system.dto;

import java.time.LocalDate;

/**
 * 毛孩檔案的「老客戶」區塊。
 *
 * @param visitedBefore 已標記為系統上線前來過
 * @param editable      系統裡已有消費紀錄的毛孩不用標記，也不能再改，不顯示表單
 */
public record VisitedBeforeView(boolean visitedBefore, LocalDate lastBathDate, boolean cat, boolean editable,
                                LocalDate today) {
}
