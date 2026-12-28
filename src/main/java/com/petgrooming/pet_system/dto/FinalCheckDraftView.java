package com.petgrooming.pet_system.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 核對頁預先帶入的已保存核對單；照片以「|」分隔，直接給 grooming-photos.js 的 data-initial-* 使用。
 * shampooFormula 沒填過時為 null（畫面改用單上的配方）。
 * firstVisitAnswer、lastBathDate 是「第一次來店嗎？」先選好的答案，沒選時為 null。
 */
public record FinalCheckDraftView(String note, String shampooFormula, String photoUrls, String photoPublicIds,
                                  String savedByName, LocalDateTime savedAt,
                                  String firstVisitAnswer, LocalDate lastBathDate) {

    private static final DateTimeFormatter LABEL_TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** 例如「15:40 由 小美 保存」 */
    public String savedLabel() {
        String time = savedAt == null ? "" : savedAt.format(LABEL_TIME) + " ";
        String who = savedByName == null || savedByName.isBlank() ? "" : "由 " + savedByName + " ";
        return time + who + "保存";
    }
}
