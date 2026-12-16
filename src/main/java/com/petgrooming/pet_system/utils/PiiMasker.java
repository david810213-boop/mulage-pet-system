package com.petgrooming.pet_system.utils;

import java.util.regex.Pattern;

/**
 * 遮罩文字裡的個資（手機號碼、LINE userId），用在 log、操作紀錄與 Sentry 回報。
 * 這些地方的讀者（開發者、第三方服務）不需要看到完整號碼，保留頭尾讓店家仍能對照是哪一位顧客。
 */
public final class PiiMasker {

    // 前後不能接英數字，避免把訂單編號、雜湊值中間的 09 開頭數字當成手機
    private static final Pattern MOBILE =
            Pattern.compile("(?<![0-9A-Za-z])(09\\d{2})[- ]?\\d{3}[- ]?(\\d{3})(?![0-9A-Za-z])");
    private static final Pattern MOBILE_INTL =
            Pattern.compile("\\+?886[- ]?9\\d{2}[- ]?\\d{3}[- ]?(\\d{3})(?![0-9A-Za-z])");
    private static final Pattern LINE_USER_ID =
            Pattern.compile("U([0-9a-f]{4})[0-9a-f]{28}(?![0-9a-f])");
    private static final Pattern LINE_BREAK = Pattern.compile("[\\r\\n]+");

    private PiiMasker() {
    }

    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String masked = MOBILE.matcher(text).replaceAll("$1***$2");
        masked = MOBILE_INTL.matcher(masked).replaceAll("+886***$1");
        return LINE_USER_ID.matcher(masked).replaceAll("U$1***");
    }

    /** 換行改成空白：使用者輸入的換行若原樣寫進 log，可以偽造出一整行假紀錄。 */
    public static String singleLine(String text) {
        return text == null ? null : LINE_BREAK.matcher(text).replaceAll(" ");
    }
}
