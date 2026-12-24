package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.enums.ServiceKind;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 一張品種價目表的完整內容，編輯頁讀取與儲存、CSV 匯入共用。 */
public record PriceSheetForm(
        @Schema(description = "適用物種") @NotNull(message = "請選擇狗或貓") PetType petType,
        @NotBlank(message = "請填寫價目表名稱") @Size(max = 40, message = "價目表名稱最多 40 個字")
        @Pattern(regexp = PriceSheetForm.NO_CONTROL, message = "價目表名稱不能換行") String name,
        @Schema(description = "不分品種都適用") boolean allBreeds,
        @Schema(description = "適用品種與別名") @NotNull @Size(max = 100, message = "一張價目表最多 100 個品種")
        List<@NotBlank(message = "品種不能空白") @Size(max = 40, message = "品種名稱最多 40 個字")
                @Pattern(regexp = PriceSheetForm.NO_CONTROL, message = "品種名稱不能換行") String> breeds,
        @NotEmpty(message = "請至少設定一項服務") @Size(max = 12, message = "一張價目表最多 12 項服務")
        List<@Valid @NotNull Service> services,
        @NotEmpty(message = "請至少設定一個體重級距") @Size(max = 15, message = "一張價目表最多 15 個體重級距")
        List<@Valid @NotNull Row> rows,
        @Schema(description = "捲毛犬種：毛長幾公分以下算短捲毛；不是捲毛犬種時是 null")
        @Min(value = 1, message = "捲毛分界要填 1 到 30 公分") @Max(value = 30, message = "捲毛分界要填 1 到 30 公分")
        Integer curlySplitCm,
        @Schema(description = "品種選單的分類，例如「長毛犬種」；沒填就用價目表名稱")
        @Size(max = 20, message = "選單分類最多 20 個字")
        @Pattern(regexp = PriceSheetForm.NO_CONTROL, message = "選單分類不能換行") String category) {

    static final String NO_CONTROL = "\\P{Cntrl}*";

    /** 不是捲毛犬種、沒有選單分類的價目表。 */
    public PriceSheetForm(PetType petType, String name, boolean allBreeds, List<String> breeds,
                          List<Service> services, List<Row> rows) {
        this(petType, name, allBreeds, breeds, services, rows, null, null);
    }

    /** 一欄：一項服務，可以再限定毛長（例如短毛、長毛價格不同）。 */
    public record Service(
            @NotBlank(message = "請填寫服務名稱") @Size(max = 30, message = "服務名稱最多 30 個字")
            @Pattern(regexp = NO_CONTROL, message = "服務名稱不能換行") String name,
            @NotNull(message = "請選擇服務種類") ServiceKind kind,
            @Schema(description = "只適用這種毛長；不分毛長時是 null") CoatType coat,
            @Schema(description = "顧客可以在 LINE 選這項") boolean bookable,
            @Schema(description = "可享會員卡折扣") boolean memberDiscount,
            @Schema(description = "服務內容說明，顧客預約時看得到") @Size(max = 200, message = "服務說明最多 200 個字")
            String description) {
    }

    /** 一列：體重級距。下限是上一列的上限，cells 依 services 的順序。 */
    public record Row(
            @Schema(description = "體重上限（公斤，含）；最後一列可以不設上限")
            @DecimalMin(value = "0.1", message = "體重要大於 0") @DecimalMax(value = "200", message = "體重上限最多 200 公斤")
            Double maxKg,
            @NotNull List<@Valid @NotNull Cell> cells) {
    }

    /** 一格：價格。沒有提供這個級距的服務時 price 是 null；區間價才有 priceMax。 */
    public record Cell(
            @Min(value = 1, message = "價格必須大於 0") @Max(value = 100_000, message = "價格最多 100000") Integer price,
            @Min(value = 1, message = "價格必須大於 0") @Max(value = 100_000, message = "價格最多 100000") Integer priceMax) {
    }
}
