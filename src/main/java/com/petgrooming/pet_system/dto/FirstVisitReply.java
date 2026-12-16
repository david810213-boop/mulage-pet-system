package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.FirstVisitAnswer;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * 核對頁「第一次來店嗎？」的回答。
 *
 * @param lastBathDate 老客戶的貓咪上次洗澡日期（選填），用來判斷 90 天回洗優惠
 */
public record FirstVisitReply(FirstVisitAnswer firstVisitAnswer,
                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate lastBathDate) {

    public static final FirstVisitReply NONE = new FirstVisitReply(null, null);
}
