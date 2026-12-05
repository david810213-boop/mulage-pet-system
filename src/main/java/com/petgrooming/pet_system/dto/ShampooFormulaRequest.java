package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

public record ShampooFormulaRequest(
        @Schema(description = "洗劑配方，空白表示清除")
        @Size(max = 500, message = "洗劑配方最多 500 字")
        String formula) {
}
