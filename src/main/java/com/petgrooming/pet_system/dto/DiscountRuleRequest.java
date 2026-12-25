package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.DiscountScope;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PetType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/** 新增或修改一項服務優惠。 */
public record DiscountRuleRequest(
        @Schema(description = "優惠種類：FIRST_VISIT 首次、REWASH 回洗、MULTI_CAT 多寵、CAMPAIGN 限期活動")
        @NotNull(message = "請選擇優惠種類") DiscountType type,
        @NotBlank(message = "請填寫優惠名稱") @Size(max = 20, message = "優惠名稱最多 20 個字")
        @Pattern(regexp = "\\P{Cntrl}*", message = "優惠名稱不能換行") String name,
        @Schema(description = "顧客在 LINE 看到的名稱；空白是跟優惠名稱相同")
        @Size(max = 20, message = "顧客看到的名稱最多 20 個字")
        @Pattern(regexp = "\\P{Cntrl}*", message = "顧客看到的名稱不能換行") String publicName,
        @Schema(description = "限定的物種；null 是狗貓都可以") PetType petType,
        @Schema(description = "付原價的百分之幾，90 是 9 折；跟 amountOff 擇一")
        @Min(value = 10, message = "折數要在 10 到 99 之間（90 是 9 折）")
        @Max(value = 99, message = "折數要在 10 到 99 之間（90 是 9 折）") Integer percent,
        @Schema(description = "整張單折多少元，只折一次；跟 percent 擇一")
        @Min(value = 1, message = "折扣金額要大於 0") @Max(value = 100_000, message = "折扣金額最多 100000") Integer amountOff,
        @NotNull(message = "請選擇適用項目") DiscountScope scope,
        @Schema(description = "回洗：距離上次洗澡未滿幾天")
        @Min(value = 1, message = "天數要在 1 到 365 之間") @Max(value = 365, message = "天數要在 1 到 365 之間") Integer windowDays,
        @Schema(description = "多寵：同一天至少幾隻")
        @Min(value = 2, message = "隻數要在 2 到 10 之間") @Max(value = 10, message = "隻數要在 2 到 10 之間") Integer minPets,
        @Schema(description = "多寵：只計算有做大美容（洗澡＋剪毛）的毛孩") boolean fullGroomOnly,
        @Schema(description = "打折後每項服務捨去到 50 元的倍數") boolean roundTail,
        @Schema(description = "服務日期從哪一天開始；null 是不限") LocalDate startDate,
        @Schema(description = "服務日期到哪一天為止（含當天）；null 是不限") LocalDate endDate,
        @Schema(description = "要跟洗澡一起消費才有優惠的服務名稱，做到其中一項就算；空的是沒有這個條件")
        @Size(max = 20, message = "一起消費的服務最多選 20 項")
        List<@NotBlank @Size(max = 100) @Pattern(regexp = "\\P{Cntrl}*") String> comboServices) {

    /** 沒有「一起消費」條件。 */
    public DiscountRuleRequest(DiscountType type, String name, String publicName, PetType petType, Integer percent,
                               Integer amountOff, DiscountScope scope, Integer windowDays, Integer minPets,
                               boolean fullGroomOnly, boolean roundTail, LocalDate startDate, LocalDate endDate) {
        this(type, name, publicName, petType, percent, amountOff, scope, windowDays, minPets, fullGroomOnly, roundTail,
                startDate, endDate, List.of());
    }
}
