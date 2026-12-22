package com.petgrooming.pet_system.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 手機版預約詳情的「過往紀錄」彈窗：最近的美容紀錄與歷次洗劑配方（只給員工看）。
 *
 * @param notes    美容紀錄，新到舊
 * @param formulas 洗劑配方，新到舊
 */
public record PetHistoryView(List<GroomingNoteView> notes, List<ShampooFormulaView> formulas) {

    /** 一筆美容紀錄：核對時填的備注、填寫的員工與照片。 */
    public record GroomingNoteView(LocalDate serviceDate, String staffName, String note, List<String> photos) {
    }

    public boolean isEmpty() {
        return notes.isEmpty() && formulas.isEmpty();
    }
}
