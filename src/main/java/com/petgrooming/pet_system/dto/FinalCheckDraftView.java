package com.petgrooming.pet_system.dto;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 核對頁預先帶入的已保存核對單；照片以「|」分隔，直接給 grooming-photos.js 的 data-initial-* 使用。 */
public record FinalCheckDraftView(String note, String shampooFormula, String photoUrls, String photoPublicIds,
                                  String savedByName, LocalDateTime savedAt) {

    private static final DateTimeFormatter LABEL_TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** 例如「15:40 由 小美 保存」 */
    public String savedLabel() {
        String time = savedAt == null ? "" : savedAt.format(LABEL_TIME) + " ";
        String who = savedByName == null || savedByName.isBlank() ? "" : "由 " + savedByName + " ";
        return time + who + "保存";
    }
}
