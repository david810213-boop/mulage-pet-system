package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.dto.ContractDocument;
import com.petgrooming.pet_system.dto.StoreConfigResponse;
import com.petgrooming.pet_system.dto.StoreInfo;
import com.petgrooming.pet_system.service.ContractService;
import com.petgrooming.pet_system.service.StoreProfileService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

/** 靜態頁面需要的店家設定：顧客端的設定檔與員工手機版的 PWA 設定。未登入也能讀取，只放公開資料。 */
@RestController
@RequiredArgsConstructor
public class StoreConfigController {

    /** 沒有版本屬性，頁面就知道還不能簽。 */
    private static final String NO_CONTRACT = "<p>店家還在準備契約，目前不能線上預約。</p>";

    private final StoreProfileService storeProfileService;
    private final ContractService contractService;
    private final ObjectMapper objectMapper;

    /**
     * 做成腳本而不是 JSON API：LIFF 頁面一開始就要用 LIFF ID 初始化，
     * 用 script 標籤載入會在頁面程式執行前就準備好，不用把每一頁的啟動流程改成非同步。
     */
    @GetMapping(value = "/liff/store-config.js", produces = "text/javascript;charset=UTF-8")
    public String liffConfig() {
        return "window.STORE = Object.freeze("
                + objectMapper.writeValueAsString(StoreConfigResponse.from(storeProfileService.current())) + ");\n";
    }

    /** 定型化契約全文：公開契約頁、預約頁與「查看契約」都載入這裡；帶 version 時是顧客簽的那一版。 */
    @GetMapping(value = "/liff/contract-body.html", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> contract(@RequestParam(required = false) String version) {
        if (version != null) {
            return ResponseEntity.of(contractService.find(version).map(ContractDocument::html));
        }
        return ResponseEntity.ok(contractService.findCurrent().map(ContractDocument::html).orElse(NO_CONTRACT));
    }

    @GetMapping(value = "/pwa/manifest.json", produces = "application/manifest+json;charset=UTF-8")
    public Map<String, Object> manifest() {
        StoreInfo store = storeProfileService.current();
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("name", store.getShortName() + " 員工");
        manifest.put("short_name", store.getShortName());
        manifest.put("description", store.getDisplayName() + " 員工手機版");
        manifest.put("id", "/m/");
        manifest.put("start_url", "/m/");
        manifest.put("scope", "/");
        manifest.put("display", "standalone");
        manifest.put("orientation", "portrait");
        manifest.put("background_color", "#eef4ef");
        manifest.put("theme_color", store.getThemeColor() == null ? "#1f3a30" : store.getThemeDarkColor());
        manifest.put("lang", "zh-Hant-TW");
        manifest.put("icons", List.of(icon(store, 192, "any"), icon(store, 512, "any"), icon(store, 512, "maskable")));
        return manifest;
    }

    private static Map<String, String> icon(StoreInfo store, int size, String purpose) {
        String uploaded = store.uploadedIcon(size);
        Map<String, String> icon = new LinkedHashMap<>();
        icon.put("src", uploaded == null ? "/pwa/icon-" + size + ".png" : uploaded);
        icon.put("sizes", size + "x" + size);
        if (uploaded == null) {
            icon.put("type", "image/png");
        }
        icon.put("purpose", purpose);
        return icon;
    }
}
