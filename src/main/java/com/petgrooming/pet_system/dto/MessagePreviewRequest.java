package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.model.MessageTemplate;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record MessagePreviewRequest(
        @Schema(description = "編輯中的文案")
        @NotNull(message = "請填寫通知內容")
        @Size(max = MessageTemplate.MAX_LENGTH, message = "通知內容最多 " + MessageTemplate.MAX_LENGTH + " 個字")
        String body) {
}
