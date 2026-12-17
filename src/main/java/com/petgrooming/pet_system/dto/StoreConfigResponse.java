package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.LiffPage;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;

/** 顧客端頁面用的公開店家設定。未登入就拿得到，只能放可以公開的資料。 */
public record StoreConfigResponse(
        boolean configured,
        String shortName,
        String displayName,
        String englishName,
        String legalName,
        String lineOfficialUrl,
        String contactText,
        String mark,
        String vipLabel,
        String assistantName,
        String logoUrl,
        String themeColor,
        String themeDarkColor,
        String lastBathDropoff,
        String lastHaircutDropoff,
        Map<String, String> liff) {

    public static StoreConfigResponse from(StoreInfo s) {
        Map<String, String> liff = new LinkedHashMap<>();
        for (LiffPage page : LiffPage.values()) {
            liff.put(page.getKey(), s.getLiffIds().get(page));
        }
        return new StoreConfigResponse(s.isConfigured(), s.getShortName(), s.getDisplayName(), s.getEnglishName(),
                s.getLegalName(), s.getLineOfficialUrl(), s.getContactText(), s.getMark(), s.getVipLabel(),
                s.getAssistantName(), s.getLogoUrl(), s.getThemeColor(), s.getThemeDarkColor(),
                text(s.getLastBathDropoffTime()), text(s.getLastHaircutDropoffTime()), liff);
    }

    private static String text(LocalTime time) {
        return time == null ? null : time.toString();
    }
}
