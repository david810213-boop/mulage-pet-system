package com.petgrooming.pet_system.dto;

import java.time.LocalDate;

/** 核對頁要不要問「第一次來店嗎？」；cat 為 true 時多問上次洗澡日期，today 是日期欄位的上限。 */
public record FirstVisitQuestion(String petName, boolean cat, LocalDate today) {
}
