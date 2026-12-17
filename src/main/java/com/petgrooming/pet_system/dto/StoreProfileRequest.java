package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.config.BusinessHours;
import com.petgrooming.pet_system.enums.LiffPage;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.Map;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

/** 後台「店家設定」的表單。圖片另外上傳。 */
@Data
public class StoreProfileRequest {

    private static final String NO_CONTROL = "\\P{Cntrl}*";
    private static final String TIME = "HH:mm";

    @NotBlank(message = "請填寫店名簡稱")
    @Size(max = 20, message = "店名簡稱最多 20 個字")
    @Pattern(regexp = NO_CONTROL, message = "店名簡稱不能換行")
    private String shortName;

    @NotBlank(message = "請填寫顯示名稱")
    @Size(max = 60, message = "顯示名稱最多 60 個字")
    @Pattern(regexp = NO_CONTROL, message = "顯示名稱不能換行")
    private String displayName;

    @Size(max = 40, message = "英文名稱最多 40 個字")
    @Pattern(regexp = NO_CONTROL, message = "英文名稱不能換行")
    private String englishName;

    @NotBlank(message = "請填寫正式名稱")
    @Size(max = 60, message = "正式名稱最多 60 個字")
    @Pattern(regexp = NO_CONTROL, message = "正式名稱不能換行")
    private String legalName;

    @Pattern(regexp = "|[0-9()+# -]{6,30}", message = "電話只能填數字與 - ( ) # +")
    private String phone;

    @Size(max = 200, message = "地址最多 200 個字")
    @Pattern(regexp = NO_CONTROL, message = "地址不能換行")
    private String address;

    @Pattern(regexp = "|@?[0-9A-Za-z._-]{2,38}", message = "官方 LINE 請填 ID，例如 @abc1234")
    private String lineOfficialId;

    @Pattern(regexp = "|https://[0-9A-Za-z.-]{3,180}/?", message = "系統網址請填 https 開頭的網域，例如 https://example.com")
    private String websiteUrl;

    @NotNull(message = "請填寫開始營業時間")
    @DateTimeFormat(pattern = TIME)
    private LocalTime openingTime;

    @NotNull(message = "請填寫打烊時間")
    @DateTimeFormat(pattern = TIME)
    private LocalTime closingTime;

    @NotNull(message = "請填寫最後接回時間")
    @DateTimeFormat(pattern = TIME)
    private LocalTime lastPickupTime;

    @NotNull(message = "請填寫完成後幾小時內接回")
    @Min(value = 1, message = "完成後幾小時內接回請填 1 到 12")
    @Max(value = 12, message = "完成後幾小時內接回請填 1 到 12")
    private Integer pickupHours = BusinessHours.DEFAULT_PICKUP_HOURS;

    @DateTimeFormat(pattern = TIME)
    private LocalTime lastBathDropoffTime;

    @DateTimeFormat(pattern = TIME)
    private LocalTime lastHaircutDropoffTime;

    @Pattern(regexp = "|#[0-9a-fA-F]{6}", message = "主色請填 # 加 6 碼色碼")
    private String themeColor;

    /** 使用員工積分與獎金；沒有送出時維持原本的設定。 */
    private Boolean pointsEnabled;

    /** 格式與「同一個頻道」由 StoreProfileService 檢查。 */
    private Map<LiffPage, String> liffIds = new EnumMap<>(LiffPage.class);
}
