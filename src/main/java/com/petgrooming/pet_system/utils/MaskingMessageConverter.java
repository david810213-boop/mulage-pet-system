package com.petgrooming.pet_system.utils;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * log 訊息輸出前統一遮罩個資（logback-spring.xml 的 %maskedMsg）。
 * 放在輸出端而不是逐處修改呼叫端，之後新增的 log 也會自動套用。
 */
public class MaskingMessageConverter extends MessageConverter {

    private static final String APP_LOGGER_PREFIX = "com.petgrooming.";

    @Override
    public String convert(ILoggingEvent event) {
        String masked = PiiMasker.mask(super.convert(event));
        // 只處理本系統的 log：Spring 啟動失敗的說明本來就是多行，合併成一行會很難讀
        return event.getLoggerName().startsWith(APP_LOGGER_PREFIX) ? PiiMasker.singleLine(masked) : masked;
    }
}
