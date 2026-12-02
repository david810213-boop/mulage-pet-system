package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class DepositRequest {

    // 店家後台人工儲值不限金額（補匯入差額等）；顧客 LINE 儲值申請的最低金額另在 CreateTopUpRequest 檢查
    @NotNull(message = "儲值金額不能為空")
    @Min(value = 1, message = "儲值金額要大於 0")
    @Schema(description = "儲值金額（店家人工儲值不限金額；未滿 5,000 不影響會員等級）", example = "8000")
    private Integer amount;

    @Schema(description = "備註（選填）")
    private String note;

    // 防重複送出的識別碼，見 IdempotencyService
    private String idempotencyKey;
}
