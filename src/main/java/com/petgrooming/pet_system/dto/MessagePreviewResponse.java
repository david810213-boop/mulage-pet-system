package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record MessagePreviewResponse(
        @Schema(description = "用範例內容代入變數後的訊息") String text,
        @Schema(description = "不能儲存的原因；沒有問題時是 null") String problem) {
}
