package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.config.BusinessHours;
import com.petgrooming.pet_system.enums.LiffPage;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.Map;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 店家設定：店名、聯絡方式、營業時間、LINE 與品牌外觀。整個系統只有一筆（id 固定為 {@link #SINGLE_ID}）。
 * 沒有這一筆代表是還沒設定的新店，見 docs/adr/0016-store-profile.md。
 */
@Entity
@Table(name = "store_profile")
@Getter
@Setter
@NoArgsConstructor
public class StoreProfile {

    public static final Long SINGLE_ID = 1L;
    public static final String DEFAULT_ASSISTANT_NAME = "AI 小助手";

    @Id
    private Long id = SINGLE_ID;

    /** 簡稱，用在句子裡與手機畫面。 */
    @Column(name = "short_name", nullable = false, length = 20)
    private String shortName;

    /** 顯示名稱，用在網頁標題與 LINE 訊息開頭。 */
    @Column(name = "display_name", nullable = false, length = 60)
    private String displayName;

    @Column(name = "english_name", length = 40)
    private String englishName;

    /** 正式名稱，用在契約。 */
    @Column(name = "legal_name", nullable = false, length = 60)
    private String legalName;

    @Column(length = 30)
    private String phone;

    @Column(length = 200)
    private String address;

    /** 官方 LINE 的 ID，含開頭的 @。 */
    @Column(name = "line_official_id", length = 40)
    private String lineOfficialId;

    /** 系統網址（https 開頭、結尾不含斜線）。 */
    @Column(name = "website_url", length = 200)
    private String websiteUrl;

    @Convert(converter = LocalTimeTextConverter.class)
    @Column(name = "opening_time", nullable = false, length = 5)
    private LocalTime openingTime;

    @Convert(converter = LocalTimeTextConverter.class)
    @Column(name = "closing_time", nullable = false, length = 5)
    private LocalTime closingTime;

    /** 最後接回毛孩的時間，可以晚於打烊。 */
    @Convert(converter = LocalTimeTextConverter.class)
    @Column(name = "last_pickup_time", nullable = false, length = 5)
    private LocalTime lastPickupTime;

    /** 美容完成後，請家長幾小時內接回。資料庫預設值是這個欄位新增前的做法，既有店家升級後不變。 */
    @Column(name = "pickup_hours", nullable = false, columnDefinition = "int not null default 2")
    private int pickupHours = BusinessHours.DEFAULT_PICKUP_HOURS;

    /** 只洗澡的毛孩最晚幾點送到；沒有規定就留空。只顯示給顧客看，不擋預約。 */
    @Convert(converter = LocalTimeTextConverter.class)
    @Column(name = "last_bath_dropoff_time", length = 5)
    private LocalTime lastBathDropoffTime;

    /** 有剪毛的毛孩最晚幾點送到；沒有規定就留空。只顯示給顧客看，不擋預約。 */
    @Convert(converter = LocalTimeTextConverter.class)
    @Column(name = "last_haircut_dropoff_time", length = 5)
    private LocalTime lastHaircutDropoffTime;

    @Column(name = "logo_url", length = 300)
    private String logoUrl;

    @Column(name = "logo_public_id", length = 200)
    private String logoPublicId;

    @Column(name = "icon_url", length = 300)
    private String iconUrl;

    @Column(name = "icon_public_id", length = 200)
    private String iconPublicId;

    /** 主色（#rrggbb）；空白代表用系統預設的配色。 */
    @Column(name = "theme_color", length = 7)
    private String themeColor;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "store_liff_ids", joinColumns = @JoinColumn(name = "store_profile_id"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "page", columnDefinition = "varchar(30) not null")
    @Column(name = "liff_id", nullable = false, length = 60)
    private Map<LiffPage, String> liffIds = new EnumMap<>(LiffPage.class);

    /** 使用員工積分與獎金；還沒設定過時是 null，既有店家視為使用、新店視為不使用。 */
    @Column(name = "points_enabled")
    private Boolean pointsEnabled;

    /** 最近一次開啟積分的日期；更早的項目不列入待補經手人。從來沒有關閉過時是 null。 */
    @Column(name = "points_since")
    private LocalDate pointsSince;

    /** 改成多店家版之前就在營運的店家；給遷移檔判斷要不要寫入原本寫死的規則，由遷移檔設定。 */
    @Column(name = "legacy_store", nullable = false, columnDefinition = "boolean not null default false")
    private boolean legacyStore;

    private LocalDateTime updatedAt;

    private String updatedBy;

    /** AI 小助手的稱呼：慕馬是慕沐村的角色，其他店用一般名稱。 */
    public String assistantName() {
        return legacyStore ? "慕馬" : DEFAULT_ASSISTANT_NAME;
    }

    public boolean usesPoints() {
        return pointsEnabled != null ? pointsEnabled : legacyStore;
    }
}
