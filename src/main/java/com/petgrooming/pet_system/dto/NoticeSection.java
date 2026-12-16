package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 預約須知的一個段落；內容是純文字，換行用 \n。 */
public record NoticeSection(
        @Schema(description = "段落標題") String title,
        @Schema(description = "內容，每個元素是一段，段落內用換行分行") List<String> paragraphs) {
}
