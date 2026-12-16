package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 新增或修改一個會員卡等級。 */
public record MemberTierRequest(
        @NotBlank(message = "請填寫等級名稱") @Size(max = 20, message = "等級名稱最多 20 個字")
        @Pattern(regexp = "\\P{Cntrl}*", message = "等級名稱不能換行") String name,
        @Schema(description = "單筆儲值多少取得")
        @Min(value = 1, message = "儲值門檻要大於 0") @Max(value = 1_000_000, message = "儲值門檻最多 1000000") int minAmount,
        @Schema(description = "服務折扣，付原價的百分之幾；100 是沒有折扣")
        @Min(value = 50, message = "服務折扣要在 50 到 100 之間（95 是 95 折）")
        @Max(value = 100, message = "服務折扣要在 50 到 100 之間（95 是 95 折）") int discountPercent,
        @Schema(description = "每次儲值加贈金額")
        @Min(value = 0, message = "贈點不能是負數") @Max(value = 100_000, message = "贈點最多 100000") int bonus,
        @Schema(description = "有效幾個月；null 是沒有期限")
        @Min(value = 1, message = "有效月數要在 1 到 120 之間") @Max(value = 120, message = "有效月數要在 1 到 120 之間")
        Integer validMonths,
        @Schema(description = "買商品時適用商品各自的會員價") boolean memberPrice,
        @Schema(description = "買商品一律打的折扣，付原價的百分之幾；null 是沒有")
        @Min(value = 50, message = "商品折扣要在 50 到 99 之間（95 是 95 折）")
        @Max(value = 99, message = "商品折扣要在 50 到 99 之間（95 是 95 折）") Integer retailPercent,
        @Schema(description = "是否還開放取得") boolean available) {
}
