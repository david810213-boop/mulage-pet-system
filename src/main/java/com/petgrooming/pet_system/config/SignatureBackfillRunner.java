package com.petgrooming.pet_system.config;

import com.petgrooming.pet_system.service.SignatureRecordService;
import io.sentry.Sentry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 把簽名留存功能上線前的契約、核對簽名補登到 signature_records。只補沒有紀錄的，可重複執行。
 *
 * 用程式而不是 Flyway SQL：內容雜湊要跟 SignatureRecord 算出來的完全一致，
 * 用 SQL 另外算一次，時區或時間格式稍有不同就會被判定成「與存檔時不符」。
 */
@Slf4j
@Component
@Order(2)
@RequiredArgsConstructor
public class SignatureBackfillRunner implements CommandLineRunner {

    private final SignatureRecordService signatureRecordService;

    @Override
    public void run(String... args) {
        try {
            int count = signatureRecordService.backfillMissing();
            if (count > 0) {
                log.info("[Backfill] 補登 {} 筆既有簽名", count);
            }
        } catch (RuntimeException e) {
            // 補登舊資料失敗不能讓整個系統開不起來；下次啟動會再試，錯誤會回報 Sentry
            log.error("[Backfill] 補登既有簽名失敗", e);
            Sentry.captureException(e);
        }
    }
}
