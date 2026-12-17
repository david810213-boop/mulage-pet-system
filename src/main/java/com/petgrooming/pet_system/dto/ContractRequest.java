package com.petgrooming.pet_system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 契約裡由店家自己填的內容，其他條文固定。編輯頁讀取與儲存共用。 */
public record ContractRequest(
        @Schema(description = "公司或商號名稱") @NotBlank(message = "請填寫公司或商號名稱")
        @Size(max = 60, message = "公司或商號名稱最多 60 個字")
        @Pattern(regexp = NO_CONTROL, message = "公司或商號名稱不能換行") String legalName,
        @Schema(description = "統一編號；沒有時留空")
        @Pattern(regexp = "|\\d{8}", message = "統一編號是 8 位數字") String taxId,
        @Schema(description = "負責人姓名") @NotBlank(message = "請填寫負責人姓名")
        @Size(max = 30, message = "負責人姓名最多 30 個字")
        @Pattern(regexp = NO_CONTROL, message = "負責人姓名不能換行") String ownerName,
        @Schema(description = "聯絡電話") @NotBlank(message = "請填寫聯絡電話") @Size(max = 30, message = "聯絡電話最多 30 個字")
        @Pattern(regexp = NO_CONTROL, message = "聯絡電話不能換行") String phone,
        @Schema(description = "電子信箱；可留空") @Size(max = 100, message = "電子信箱最多 100 個字")
        @Pattern(regexp = NO_CONTROL, message = "電子信箱不能換行") String email,
        @Schema(description = "Instagram 帳號；可留空") @Size(max = 60, message = "IG 帳號最多 60 個字")
        @Pattern(regexp = NO_CONTROL, message = "IG 帳號不能換行") String instagram,
        @Schema(description = "官方 LINE ID；可留空") @Size(max = 60, message = "官方 LINE 最多 60 個字")
        @Pattern(regexp = NO_CONTROL, message = "官方 LINE 不能換行") String lineId,
        @Schema(description = "營業時間", example = "10:00–18:00") @NotBlank(message = "請填寫營業時間")
        @Size(max = 40, message = "營業時間最多 40 個字")
        @Pattern(regexp = NO_CONTROL, message = "營業時間不能換行") String businessHours,
        @Schema(description = "固定公休；可留空") @Size(max = 60, message = "固定公休最多 60 個字")
        @Pattern(regexp = NO_CONTROL, message = "固定公休不能換行") String closedDays,
        @Schema(description = "營業地址") @NotBlank(message = "請填寫營業地址") @Size(max = 120, message = "營業地址最多 120 個字")
        @Pattern(regexp = NO_CONTROL, message = "營業地址不能換行") String address,
        @Schema(description = "公開契約頁的網址") @NotBlank(message = "請填寫公開契約頁的網址")
        @Size(max = 200, message = "網址最多 200 個字")
        @Pattern(regexp = "https://\\S+", message = "公開契約頁的網址要以 https:// 開頭") String publicUrl,
        @Schema(description = "第一審管轄法院", example = "新北地方法院") @NotBlank(message = "請填寫管轄法院")
        @Size(max = 30, message = "管轄法院最多 30 個字")
        @Pattern(regexp = "\\P{Cntrl}*地方法院", message = "管轄法院請填「○○地方法院」") String court,
        @Schema(description = "通知完成後幾小時內接回") @NotNull(message = "請填寫幾小時內接回")
        @Min(value = 1, message = "接回時限要在 1 到 12 小時之間")
        @Max(value = 12, message = "接回時限要在 1 到 12 小時之間") Integer pickupHours,
        @Schema(description = "逾時費，每小時多少元") @NotNull(message = "請填寫每小時逾時費")
        @Min(value = 1, message = "逾時費要在 1 到 9999 元之間")
        @Max(value = 9999, message = "逾時費要在 1 到 9999 元之間") Integer lateFeePerHour,
        @Schema(description = "服務前解約的行政手續費；0 是不收") @NotNull(message = "請填寫解約手續費，不收請填 0")
        @Min(value = 0, message = "解約手續費不能是負數")
        @Max(value = 1000, message = "解約手續費依規定最多 1000 元") Integer cancelFee,
        @Schema(description = "條文註明手續費不超過契約總費用的 5%") boolean cancelFeeCapped,
        @Schema(description = "合作動物醫院，至少一家") @NotNull(message = "請至少填一家合作動物醫院")
        @Size(min = 1, max = 3, message = "合作動物醫院請填 1 到 3 家") List<@Valid @NotNull Clinic> clinics) {

    static final String NO_CONTROL = "\\P{Cntrl}*";

    public record Clinic(
            @NotBlank(message = "請填寫動物醫院名稱") @Size(max = 40, message = "動物醫院名稱最多 40 個字")
            @Pattern(regexp = NO_CONTROL, message = "動物醫院名稱不能換行") String name,
            @NotBlank(message = "請填寫動物醫院電話") @Size(max = 30, message = "動物醫院電話最多 30 個字")
            @Pattern(regexp = NO_CONTROL, message = "動物醫院電話不能換行") String phone,
            @NotBlank(message = "請填寫動物醫院地址") @Size(max = 120, message = "動物醫院地址最多 120 個字")
            @Pattern(regexp = NO_CONTROL, message = "動物醫院地址不能換行") String address) {
    }
}
