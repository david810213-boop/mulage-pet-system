package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.notification.LineMessagingService;
import com.petgrooming.pet_system.notification.LineMessagingService.QuotaUsage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.time.ZoneId;

/**
 * LINE 官方帳號推播額度提醒。額度用完後 LINE 會直接拒絕推播，顧客收不到預約確認、前一天提醒與美容完成通知，
 * 店家畫面卻看不出異常（2026-12 發生過），所以用量達九成時用 LINE 通知管理員，並回報 Sentry。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LinePushQuotaAlertService {

    static final int ALERT_PERCENT = 90;
    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");

    private final LineMessagingService lineMessagingService;
    private final UserService userService;

    // 同一個月只通知一次；重新部署後會清空，最多多通知一次，可以接受
    private volatile YearMonth alertedMonth;

    /** 營業時間內每兩小時檢查一次，額度在一天內用到九成時也來得及處理。 */
    @Scheduled(cron = "0 0 10-20/2 * * *", zone = "Asia/Taipei")
    public void checkQuota() {
        lineMessagingService.monthlyUsage().ifPresent(this::alertIfNeeded);
    }

    void alertIfNeeded(QuotaUsage usage) {
        log.info("[LINE推播] 本月推播用量 {} / {}", usage.used(), usage.limit());
        YearMonth now = YearMonth.now(TAIPEI);
        if (usage.percent() < ALERT_PERCENT || now.equals(alertedMonth)) {
            return;
        }
        alertedMonth = now;
        String text = String.format(
                "【LINE 訊息額度提醒】%n本月官方帳號推播已用 %d / %d 則（%d%%）。%n"
                        + "用完後客人會收不到預約確認、前一天提醒與美容完成通知，"
                        + "請到 LINE 官方帳號管理後台「方案」確認，必要時升級或先改用聊天室手動傳送。",
                usage.used(), usage.limit(), usage.percent());
        for (User u : userService.activeAdmins()) {
            if (u.getLineUserId() != null && !u.getLineUserId().isBlank()) {
                lineMessagingService.pushText(u.getLineUserId(), text);
            }
        }
        lineMessagingService.reportWarning(
                "LINE 官方帳號本月推播用量 " + usage.percent() + "%（" + usage.used() + " / " + usage.limit() + "）",
                "line-quota", "used=" + usage.used() + ", limit=" + usage.limit());
    }
}
