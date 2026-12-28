package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.LiffPage;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;
import java.util.Map;
import lombok.Builder;
import lombok.Value;

/** 目前的店家設定（唯讀），給頁面、訊息與預約規則使用。還沒設定的新店會是中性的預設值。 */
@Value
@Builder
public class StoreInfo {

    private static final String DEFAULT_ICON = "/pwa/icon-192.png";
    private static final String UPLOADED_PREFIX = "https://";
    private static final int VIP_NAME_MAX = 10;

    /** 店家是否已經填過設定。 */
    boolean configured;

    String shortName;
    String displayName;
    String englishName;
    String legalName;
    String phone;
    String address;
    String lineOfficialId;
    String websiteUrl;

    LocalTime openingTime;
    LocalTime closingTime;
    LocalTime lastPickupTime;
    /** 美容完成後，請家長幾小時內接回。 */
    int pickupHours;
    LocalTime lastBathDropoffTime;
    LocalTime lastHaircutDropoffTime;

    String logoUrl;
    String iconUrl;
    String themeColor;

    Map<LiffPage, String> liffIds;

    /** AI 小助手的稱呼，後台與 LIFF 顯示用。 */
    String assistantName;

    /** 使用員工積分與獎金；不使用時相關的頁面與文字都不出現，也不記錄積分。 */
    boolean pointsEnabled;
    /** 積分從哪一天開始使用；null 是從一開始。 */
    LocalDate pointsSince;

    /** 做了調理就一定要填洗劑配方才能完成核對。這是既有店家自己的規定，其他店選填。 */
    boolean formulaRequired;
    /** 員工 KPI，以及為了統計 KPI 而規定的「結帳一定要選銷售美容師」。既有店家自己的規定，其他店不使用。 */
    boolean staffKpiEnabled;

    /** 這一天的服務要不要計算積分。 */
    public boolean countsPoints(LocalDate serviceDate) {
        return pointsEnabled && (pointsSince == null || serviceDate == null || !serviceDate.isBefore(pointsSince));
    }

    /** 加官方 LINE 好友的網址；沒有設定時是 null。 */
    public String getLineOfficialUrl() {
        return lineOfficialId == null ? null : "https://line.me/R/ti/p/" + lineOfficialId;
    }

    /** 請顧客聯絡店家的說法，放在「請」後面。 */
    public String getContactText() {
        return "聯繫官方 LINE 客服" + (phone == null ? "" : "或致電 " + phone);
    }

    /** 員工綁定 LINE 用的 LIFF 網址；沒有設定時是 null。 */
    public String getLiffBindUrl() {
        String id = liffIds.get(LiffPage.BIND_LINE);
        return id == null ? null : "https://liff.line.me/" + id;
    }

    /** LIFF ID 的格式是「LINE Login 頻道 ID-代碼」，從任何一個 LIFF ID 都能取得頻道 ID；都沒設定時是空字串。 */
    public String getLiffChannelId() {
        return liffIds.values().stream().findFirst()
                .map(id -> id.substring(0, id.indexOf('-')))
                .orElse("");
    }

    /** 店名的第一個字，沒有上傳圖示時當作標誌。 */
    public String getMark() {
        return shortName.substring(0, shortName.offsetByCodePoints(0, 1));
    }

    /** LIFF 首頁儲值卡上的字樣。店名太長時手機上會跟右邊的會員卡名稱擠成兩行，只留 VIP。 */
    public String getVipLabel() {
        String name = englishName == null ? "" : englishName.replaceFirst("(?i)\\s+pet$", "");
        return name.length() > VIP_NAME_MAX ? "VIP" : (name + " VIP").strip().toUpperCase(Locale.ROOT);
    }

    public String getFaviconUrl() {
        return iconUrl == null ? DEFAULT_ICON : iconUrl;
    }

    /** 店家上傳的圖示縮成指定邊長；沒有上傳時是 null，由呼叫端用內建的腳印圖示。 */
    public String uploadedIcon(int size) {
        if (iconUrl == null || !iconUrl.startsWith(UPLOADED_PREFIX)) {
            return null;
        }
        return iconUrl.replaceFirst("/upload/", "/upload/c_fill,w_" + size + ",h_" + size + "/");
    }

    /** 主色加深三成，用在標題列與按鈕；沒有設定主色時是 null。 */
    public String getThemeDarkColor() {
        if (themeColor == null) {
            return null;
        }
        int rgb = Integer.parseInt(themeColor.substring(1), 16);
        int red = (rgb >> 16 & 0xff) * 7 / 10;
        int green = (rgb >> 8 & 0xff) * 7 / 10;
        int blue = (rgb & 0xff) * 7 / 10;
        return String.format("#%02x%02x%02x", red, green, blue);
    }
}
