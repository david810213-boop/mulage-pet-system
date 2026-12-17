package com.petgrooming.pet_system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** 修改顧客申請儲值的單筆最低金額。 */
public record MinTopUpRequest(
        @Min(value = 1, message = "最低儲值金額要大於 0")
        @Max(value = 1_000_000, message = "最低儲值金額最多 1000000") int amount) {
}
