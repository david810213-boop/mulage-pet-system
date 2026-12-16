package com.petgrooming.pet_system.utils;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PiiMaskerTest {

    @Test
    void masksMobileNumbersInAnyCommonFormat() {
        assertThat(PiiMasker.mask("電話由 0912345678 改為 0987-654-321")).isEqualTo("電話由 0912***678 改為 0987***321");
        assertThat(PiiMasker.mask("+886 912 345 678")).isEqualTo("+886***678");
        assertThat(PiiMasker.mask("0912 345 678")).isEqualTo("0912***678");
    }

    @Test
    void masksLineUserId() {
        assertThat(PiiMasker.mask("會員 line_U0123456789abcdef0123456789abcdef"))
                .isEqualTo("會員 line_U0123***");
    }

    @Test
    void leavesOtherNumbersAlone() {
        String text = "預約 #1091234567890，金額 $1200，日期 2026-12-16，id a0912345678";
        assertThat(PiiMasker.mask(text)).isEqualTo(text);
        assertThat(PiiMasker.mask(null)).isNull();
        assertThat(PiiMasker.mask("")).isEmpty();
    }

    @Test
    void logConverterMasksAndRemovesLineBreaksFromAppLogs() {
        MaskingMessageConverter converter = new MaskingMessageConverter();
        assertThat(converter.convert(event("com.petgrooming.pet_system.Any", "原因：{}", "打 0912345678\n假的一行")))
                .isEqualTo("原因：打 0912***678 假的一行");
        assertThat(converter.convert(event("org.springframework.boot.Any", "第一行\n第二行 {}", "0912345678")))
                .isEqualTo("第一行\n第二行 0912***678");
    }

    private static LoggingEvent event(String logger, String message, Object arg) {
        return new LoggingEvent("test", new LoggerContext().getLogger(logger), Level.INFO, message, null, new Object[]{arg});
    }
}
