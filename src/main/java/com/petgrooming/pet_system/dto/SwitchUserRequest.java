package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record SwitchUserRequest(
        @Schema(description = "要切換成哪位員工（使用者 id）")
        @NotNull(message = "請選擇要切換的帳號")
        Long targetUserId,

        @Schema(description = "目標帳號自己的 4 位數 PIN 碼")
        @NotNull(message = "請輸入 PIN 碼")
        @Pattern(regexp = "\\d{4}", message = "PIN 碼是 4 位數字")
        String pin) {
}
