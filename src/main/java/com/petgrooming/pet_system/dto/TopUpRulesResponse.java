package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 顧客錢包頁顯示的儲值規則。 */
public record TopUpRulesResponse(
        @Schema(description = "LINE 申請儲值的單筆最低金額") int minTopUp,
        @Schema(description = "還開放取得的等級，門檻由低到高") List<MemberTierResponse> tiers) {
}
