package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/** 零售報表頁的表單送出後，回到報表時要保留的篩選條件。 */
public record RetailReportFilterRequest(
        @Schema(description = "開始日期") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fFrom,
        @Schema(description = "結束日期") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fTo,
        @Schema(description = "商品 id") Long fProduct,
        @Schema(description = "銷售美容師 id，0＝未指定") Long fSeller) {
}
