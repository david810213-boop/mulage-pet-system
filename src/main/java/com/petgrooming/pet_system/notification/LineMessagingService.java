package com.petgrooming.pet_system.notification;

import io.sentry.Sentry;
import io.sentry.SentryLevel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * LINE 官方帳號推播訊息（Messaging API push message）。
 *
 * 注意：這跟顧客登入用的 LINE Login 是「不同的 channel」。
 * 要讓這個服務真正動起來，店家需要：
 *   1. 到 LINE Developers Console 建立（或使用既有的）Messaging API channel
 *      —— 通常跟 LIFF 綁在同一個 Provider 底下的官方帳號
 *   2. 在該 channel 頁面「Messaging API」分頁，簽發一組長效 Channel Access Token
 *   3. 用環境變數帶進系統：LINE_MESSAGING_CHANNEL_ACCESS_TOKEN=xxxxx
 *
 * 在正式申請好 token 之前，這個服務會自動跳過發送、只記 log，不會讓系統噴錯。
 */
@Slf4j
@Service
public class LineMessagingService {

    @Value("${line.messaging.channel-access-token:}")
    private String channelAccessToken;

    private final RestClient restClient = RestClient.builder().requestFactory(withTimeouts()).build();

    /** 推播在資料庫交易裡同步執行，LINE 沒有回應時不能一直等。 */
    private static SimpleClientHttpRequestFactory withTimeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(8));
        return factory;
    }

    /**
     * 推播一則純文字訊息給指定的 LINE 使用者。
     * @param lineUserId 對方的 LINE userId（User.lineUserId，登入時取得）
     * @param text       訊息內容
     */
    public void pushText(String lineUserId, String text) {
        if (lineUserId == null || lineUserId.isBlank()) {
            log.info("[LINE推播] 略過發送：此會員沒有綁定 LINE（可能是帳密註冊）");
            return;
        }
        if (channelAccessToken == null || channelAccessToken.isBlank()) {
            // 不印訊息內容：裡面有顧客與毛孩姓名、預約時間
            log.warn("[LINE推播] 尚未設定 LINE_MESSAGING_CHANNEL_ACCESS_TOKEN，訊息未送出（{} 字）", text.length());
            return;
        }

        try {
            restClient.post()
                    .uri("https://api.line.me/v2/bot/message/push")
                    .header("Authorization", "Bearer " + channelAccessToken)
                    .header("Content-Type", "application/json")
                    .body(Map.of(
                            "to", lineUserId,
                            "messages", List.of(Map.of("type", "text", "text", text))
                    ))
                    .retrieve()
                    .toBodilessEntity();
            log.info("[LINE推播] 已發送給 {}", lineUserId);
        } catch (RestClientResponseException e) {
            // 推播失敗（額度用完、token 失效、對方封鎖官方帳號等）不應該讓核心業務動作（例如確認預約）失敗，
            // 交易照常完成；但要回報 Sentry，否則店家畫面一切正常、顧客卻收不到通知，沒人會發現。
            int status = e.getStatusCode().value();
            String body = e.getResponseBodyAsString();
            log.warn("[LINE推播] 發送失敗，不影響主要操作。HTTP {}：{}", status, body);
            reportToSentry("LINE 推播失敗 HTTP " + status + (status == 429 ? "（可能是本月訊息額度用完）" : ""),
                    "line-push-" + status, body);
        } catch (Exception e) {
            log.warn("[LINE推播] 發送失敗，不影響主要操作。原因：{}", e.getMessage());
            reportToSentry("LINE 推播失敗：" + e.getClass().getSimpleName(), "line-push-error", e.getMessage());
        }
    }

    /** 本月推播用量與上限；方案沒有上限、沒設定 token 或查詢失敗時回傳 empty。 */
    public Optional<QuotaUsage> monthlyUsage() {
        if (channelAccessToken == null || channelAccessToken.isBlank()) {
            return Optional.empty();
        }
        try {
            Map<?, ?> quota = getJson("https://api.line.me/v2/bot/message/quota");
            Map<?, ?> usage = getJson("https://api.line.me/v2/bot/message/quota/consumption");
            if (quota == null || usage == null || !"limited".equals(quota.get("type"))) {
                return Optional.empty();
            }
            return Optional.of(new QuotaUsage(((Number) usage.get("totalUsage")).longValue(),
                    ((Number) quota.get("value")).longValue()));
        } catch (Exception e) {
            log.warn("[LINE推播] 查詢本月用量失敗：{}", e.getMessage());
            return Optional.empty();
        }
    }

    /** 回報一則警告到 Sentry；同一個 fingerprint 歸成同一個 issue。 */
    public void reportWarning(String message, String fingerprint, String detail) {
        reportToSentry(message, fingerprint, detail);
    }

    public record QuotaUsage(long used, long limit) {
        public int percent() {
            return limit <= 0 ? 0 : (int) (used * 100 / limit);
        }
    }

    private Map<?, ?> getJson(String url) {
        return restClient.get()
                .uri(url)
                .header("Authorization", "Bearer " + channelAccessToken)
                .retrieve()
                .body(Map.class);
    }

    // 同一種失敗歸成同一個 Sentry issue（依 fingerprint），不會一則推播一個 issue 洗版
    private void reportToSentry(String message, String fingerprint, String detail) {
        Sentry.withScope(scope -> {
            scope.setFingerprint(List.of(fingerprint));
            scope.setTag("feature", "line-push");
            scope.setExtra("detail", detail == null ? "" : detail);
            Sentry.captureMessage(message, SentryLevel.WARNING);
        });
    }
}
