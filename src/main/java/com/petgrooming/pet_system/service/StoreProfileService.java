package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.config.BusinessHours;
import com.petgrooming.pet_system.dto.StoreInfo;
import com.petgrooming.pet_system.dto.StoreProfileRequest;
import com.petgrooming.pet_system.enums.LiffPage;
import com.petgrooming.pet_system.enums.StoreImageKind;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.exception.MediaException;
import com.petgrooming.pet_system.model.StoreProfile;
import com.petgrooming.pet_system.repository.StoreProfileRepository;
import com.petgrooming.pet_system.service.CloudinaryService.UploadResult;
import com.petgrooming.pet_system.utils.ImageFileType;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * 店家設定。每個頁面與每則訊息都會用到，所以設定過的內容會留在記憶體，存檔後才重新讀取。
 * 還沒設定的新店用中性的預設值，不會出現其他店家的資料，見 docs/adr/0016-store-profile.md。
 */
@Service
public class StoreProfileService {

    private static final Pattern LIFF_ID = Pattern.compile("[0-9]{6,20}-[0-9A-Za-z]{4,20}");
    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;
    private static final String IMAGE_FOLDER = "store";
    /** 主色上面會放白字，對比至少要 4.5 才看得清楚（WCAG AA）。 */
    private static final double MIN_CONTRAST = 4.5;

    private static final StoreInfo NOT_CONFIGURED = StoreInfo.builder()
            .shortName("寵物美容").displayName("寵物美容管理系統").legalName("寵物美容")
            .openingTime(BusinessHours.DEFAULT_OPENING).closingTime(BusinessHours.DEFAULT_CLOSING)
            .lastPickupTime(BusinessHours.DEFAULT_LAST_PICKUP).pickupHours(BusinessHours.DEFAULT_PICKUP_HOURS)
            .liffIds(Map.of()).assistantName(StoreProfile.DEFAULT_ASSISTANT_NAME)
            .build();

    private final StoreProfileRepository repository;
    private final CloudinaryService cloudinaryService;
    private final TransactionTemplate ownTransaction;
    private final Object cacheLock = new Object();
    private volatile StoreInfo cached;

    public StoreProfileService(StoreProfileRepository repository, CloudinaryService cloudinaryService,
                               PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.cloudinaryService = cloudinaryService;
        // 讀取用獨立的交易，避免外層交易開始得較早，把存檔前的舊內容又留進記憶體；
        // 寫入也要在清除記憶體之前就完成提交
        this.ownTransaction = new TransactionTemplate(transactionManager);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** 目前的店家設定。 */
    public StoreInfo current() {
        StoreInfo info = cached;
        if (info != null) {
            return info;
        }
        synchronized (cacheLock) {
            if (cached == null) {
                // 沒有資料時不留在記憶體：網站開始接受連線時遷移檔可能還沒跑完，
                // 這時候留下「還沒設定」的結果，既有店家的店名就會一直不見，直到下次存檔
                cached = ownTransaction.execute(status -> repository.findById(StoreProfile.SINGLE_ID)
                        .map(StoreProfileService::toInfo).orElse(null));
            }
            return cached == null ? NOT_CONFIGURED : cached;
        }
    }

    /** 設定頁的表單內容；新店的店名留空，讓管理員自己填。 */
    public StoreProfileRequest form() {
        StoreInfo info = current();
        StoreProfileRequest form = new StoreProfileRequest();
        form.setOpeningTime(info.getOpeningTime());
        form.setClosingTime(info.getClosingTime());
        form.setLastPickupTime(info.getLastPickupTime());
        form.setPickupHours(info.getPickupHours());
        if (!info.isConfigured()) {
            return form;
        }
        form.setShortName(info.getShortName());
        form.setDisplayName(info.getDisplayName());
        form.setEnglishName(info.getEnglishName());
        form.setLegalName(info.getLegalName());
        form.setPhone(info.getPhone());
        form.setAddress(info.getAddress());
        form.setLineOfficialId(info.getLineOfficialId());
        form.setWebsiteUrl(info.getWebsiteUrl());
        form.setLastBathDropoffTime(info.getLastBathDropoffTime());
        form.setLastHaircutDropoffTime(info.getLastHaircutDropoffTime());
        form.setThemeColor(info.getThemeColor());
        form.setPointsEnabled(info.isPointsEnabled());
        form.getLiffIds().putAll(info.getLiffIds());
        return form;
    }

    /**
     * 儲存店家設定。
     *
     * @return 有變動的項目說明（改前與改後），寫操作紀錄用
     */
    public List<String> update(StoreProfileRequest form, String username) {
        validateHours(form);
        validateThemeColor(blankToNull(form.getThemeColor()));
        Map<LiffPage, String> liffIds = validLiffIds(form.getLiffIds());

        List<String> changes = new ArrayList<>();
        save(username, p -> {
            change(changes, "店名簡稱", p.getShortName(), blankToNull(form.getShortName()), p::setShortName);
            change(changes, "顯示名稱", p.getDisplayName(), blankToNull(form.getDisplayName()), p::setDisplayName);
            change(changes, "英文名稱", p.getEnglishName(), blankToNull(form.getEnglishName()), p::setEnglishName);
            change(changes, "正式名稱", p.getLegalName(), blankToNull(form.getLegalName()), p::setLegalName);
            change(changes, "電話", p.getPhone(), blankToNull(form.getPhone()), p::setPhone);
            change(changes, "地址", p.getAddress(), blankToNull(form.getAddress()), p::setAddress);
            change(changes, "官方 LINE", p.getLineOfficialId(), officialId(form.getLineOfficialId()), p::setLineOfficialId);
            change(changes, "系統網址", p.getWebsiteUrl(), website(form.getWebsiteUrl()), p::setWebsiteUrl);
            change(changes, "開始營業", p.getOpeningTime(), form.getOpeningTime(), p::setOpeningTime);
            change(changes, "打烊", p.getClosingTime(), form.getClosingTime(), p::setClosingTime);
            change(changes, "最後接回", p.getLastPickupTime(), form.getLastPickupTime(), p::setLastPickupTime);
            change(changes, "完成後幾小時內接回", p.getPickupHours(), form.getPickupHours(), p::setPickupHours);
            change(changes, "洗澡最後送到", p.getLastBathDropoffTime(), form.getLastBathDropoffTime(),
                    p::setLastBathDropoffTime);
            change(changes, "剪毛最後送到", p.getLastHaircutDropoffTime(), form.getLastHaircutDropoffTime(),
                    p::setLastHaircutDropoffTime);
            change(changes, "主色", p.getThemeColor(), lowerCase(form.getThemeColor()), p::setThemeColor);
            changePoints(changes, p, form.getPointsEnabled());
            for (LiffPage page : LiffPage.values()) {
                change(changes, "LIFF ID（" + page.getLabel() + "）", p.getLiffIds().get(page), liffIds.get(page), id -> {
                    if (id == null) {
                        p.getLiffIds().remove(page);
                    } else {
                        p.getLiffIds().put(page, id);
                    }
                });
            }
        });
        return changes;
    }

    private static void changePoints(List<String> changes, StoreProfile p, Boolean enabled) {
        if (enabled == null || enabled == p.usesPoints()) {
            return;
        }
        changes.add("員工積分與獎金：" + (enabled ? "不使用 → 使用" : "使用 → 不使用"));
        p.setPointsEnabled(enabled);
        if (enabled) {
            p.setPointsSince(LocalDate.now());
        }
    }

    /** 換 Logo 或圖示，換好後刪掉舊的圖。 */
    public void changeImage(StoreImageKind kind, MultipartFile file, String username) {
        if (!current().isConfigured()) {
            throw new BusinessException("請先儲存店家資料，再上傳圖片");
        }
        validateImage(file);
        UploadResult uploaded = cloudinaryService.upload(file, IMAGE_FOLDER);
        List<String> replaced = new ArrayList<>();
        try {
            save(username, p -> {
                if (kind == StoreImageKind.LOGO) {
                    replaced.add(Objects.toString(p.getLogoPublicId(), ""));
                    p.setLogoUrl(uploaded.url());
                    p.setLogoPublicId(uploaded.publicId());
                } else {
                    replaced.add(Objects.toString(p.getIconPublicId(), ""));
                    p.setIconUrl(uploaded.url());
                    p.setIconPublicId(uploaded.publicId());
                }
            });
        } catch (RuntimeException e) {
            cloudinaryService.deleteQuietly(uploaded.publicId());
            throw e;
        }
        replaced.forEach(cloudinaryService::deleteQuietly);
    }

    private void save(String username, Consumer<StoreProfile> edit) {
        ownTransaction.executeWithoutResult(status -> {
            StoreProfile profile = repository.findById(StoreProfile.SINGLE_ID).orElseGet(StoreProfile::new);
            edit.accept(profile);
            profile.setUpdatedAt(LocalDateTime.now());
            profile.setUpdatedBy(username);
            repository.save(profile);
        });
        // 跟讀取用同一把鎖：正在讀取舊內容的請求會先寫完，再被這裡清掉
        synchronized (cacheLock) {
            cached = null;
        }
    }

    private static void validateHours(StoreProfileRequest form) {
        LocalTime opening = form.getOpeningTime();
        LocalTime closing = form.getClosingTime();
        if (!isSlotBoundary(opening) || !isSlotBoundary(closing)) {
            throw new BusinessException("開始營業與打烊時間要以 " + BusinessHours.SLOT_MINUTES + " 分鐘為單位，例如 10:00、10:30");
        }
        if (!closing.isAfter(opening)) {
            throw new BusinessException("打烊時間必須晚於開始營業時間");
        }
        if (!form.getLastPickupTime().isAfter(opening)) {
            throw new BusinessException("最後接回時間必須晚於開始營業時間");
        }
    }

    private static boolean isSlotBoundary(LocalTime time) {
        return time.getMinute() % BusinessHours.SLOT_MINUTES == 0 && time.getSecond() == 0;
    }

    private static void validateThemeColor(String color) {
        if (color != null && contrastWithWhite(color) < MIN_CONTRAST) {
            throw new BusinessException("主色太淺，上面的白字會看不清楚，請選深一點的顏色");
        }
    }

    /** WCAG 的對比計算：（較亮＋0.05）÷（較暗＋0.05），白色的亮度是 1。 */
    private static double contrastWithWhite(String hex) {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        double luminance = 0.2126 * linear(rgb >> 16 & 0xff) + 0.7152 * linear(rgb >> 8 & 0xff)
                + 0.0722 * linear(rgb & 0xff);
        return 1.05 / (luminance + 0.05);
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static Map<LiffPage, String> validLiffIds(Map<LiffPage, String> submitted) {
        Map<LiffPage, String> ids = new EnumMap<>(LiffPage.class);
        submitted.forEach((page, value) -> {
            String id = blankToNull(value);
            if (id == null) {
                return;
            }
            if (!LIFF_ID.matcher(id).matches()) {
                throw new BusinessException("「" + page.getLabel() + "」的 LIFF ID 格式不正確，例如 1234567890-AbCdEfGh");
            }
            ids.put(page, id);
        });
        if (ids.values().stream().map(id -> id.substring(0, id.indexOf('-'))).distinct().count() > 1) {
            throw new BusinessException("LIFF ID 前面的數字不一致，請確認都是同一個 LINE Login 頻道底下的 LIFF");
        }
        if (ids.values().stream().distinct().count() < ids.size()) {
            throw new BusinessException("有兩個頁面填了相同的 LIFF ID，每個頁面要用各自的 LIFF");
        }
        return ids;
    }

    private static void validateImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new MediaException("請選擇要上傳的圖片");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new MediaException("圖片不能超過 2MB");
        }
        try {
            if (!ImageFileType.isPngJpegOrWebp(file.getBytes())) {
                throw new MediaException("只能上傳 PNG、JPG 或 WebP 圖片");
            }
        } catch (IOException e) {
            throw new MediaException("圖片讀取失敗，請重新選擇檔案");
        }
    }

    private static <T> void change(List<String> changes, String label, T before, T after, Consumer<T> setter) {
        if (Objects.equals(before, after)) {
            return;
        }
        setter.accept(after);
        changes.add(label + "：" + Objects.toString(before, "（空白）") + " → " + Objects.toString(after, "（空白）"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String lowerCase(String color) {
        String value = blankToNull(color);
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    private static String officialId(String input) {
        String id = blankToNull(input);
        return id == null || id.startsWith("@") ? id : "@" + id;
    }

    private static String website(String input) {
        String url = blankToNull(input);
        return url != null && url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static StoreInfo toInfo(StoreProfile p) {
        return StoreInfo.builder().configured(true)
                .shortName(p.getShortName()).displayName(p.getDisplayName())
                .englishName(p.getEnglishName()).legalName(p.getLegalName())
                .phone(p.getPhone()).address(p.getAddress())
                .lineOfficialId(p.getLineOfficialId()).websiteUrl(p.getWebsiteUrl())
                .openingTime(p.getOpeningTime()).closingTime(p.getClosingTime()).lastPickupTime(p.getLastPickupTime())
                .pickupHours(p.getPickupHours())
                .lastBathDropoffTime(p.getLastBathDropoffTime()).lastHaircutDropoffTime(p.getLastHaircutDropoffTime())
                .logoUrl(p.getLogoUrl()).iconUrl(p.getIconUrl()).themeColor(p.getThemeColor())
                .liffIds(Map.copyOf(p.getLiffIds())).assistantName(p.assistantName())
                .pointsEnabled(p.usesPoints()).pointsSince(p.getPointsSince())
                .formulaRequired(p.isLegacyStore())
                .staffKpiEnabled(p.isLegacyStore() && p.usesPoints())
                .build();
    }
}
