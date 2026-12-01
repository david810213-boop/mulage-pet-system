package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** 店家手動將匯入的會員資料合併到既有帳號。 */
public record MemberMergeRequest(
        @NotBlank(message = "請選擇要合併的匯入資料") String importedUsername,
        @NotBlank(message = "請選擇要合併到的會員帳號") String targetUsername,
        @Schema(description = "true＝電話改用匯入資料的；false＝保留目標帳號的；不帶＝目標帳號沒有電話時才帶入匯入資料的")
        Boolean useImportedPhone) {
}
