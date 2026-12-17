package com.petgrooming.pet_system.utils;

/** 1 到 9999 的整數轉成中文數字，例如 200 是「二百」；契約條文的金額與時數使用。 */
public final class ChineseNumber {

    private static final String DIGITS = "零一二三四五六七八九";
    private static final String[] UNITS = {"", "十", "百", "千"};
    private static final int MAX = 9999;

    private ChineseNumber() {
    }

    public static String of(int number) {
        if (number < 1 || number > MAX) {
            throw new IllegalArgumentException("只支援 1 到 9999：" + number);
        }
        String digits = String.valueOf(number);
        StringBuilder text = new StringBuilder();
        boolean skippedZero = false;
        for (int i = 0; i < digits.length(); i++) {
            int digit = digits.charAt(i) - '0';
            if (digit == 0) {
                skippedZero = true;
                continue;
            }
            if (skippedZero) {
                text.append(DIGITS.charAt(0));
                skippedZero = false;
            }
            text.append(DIGITS.charAt(digit)).append(UNITS[digits.length() - 1 - i]);
        }
        // 10 到 19 習慣寫「十二」，不寫「一十二」
        return number >= 10 && number < 20 ? text.substring(1) : text.toString();
    }
}
