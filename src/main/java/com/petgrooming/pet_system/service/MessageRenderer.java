package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.MessageVariable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把文案裡的變數換成實際內容。只做一次文字取代，不使用範本引擎，店家與顧客輸入的文字都不會被當成程式執行。
 * 只放一個變數的那一行，變數沒有內容時整行拿掉。
 */
final class MessageRenderer {

    private static final Pattern VARIABLE = Pattern.compile("\\{([^{}\\n]*)}");
    private static final Pattern CONTROL_EXCEPT_NEWLINE = Pattern.compile("[\\p{Cntrl}&&[^\\n]]");

    private MessageRenderer() {
    }

    /** 沒有提供內容的變數會照原樣留在訊息裡。 */
    static String render(String template, Map<MessageVariable, String> values) {
        List<String> lines = new ArrayList<>();
        for (String line : template.split("\n", -1)) {
            Matcher alone = VARIABLE.matcher(line.strip());
            if (!alone.matches() || !value(alone, values).isEmpty()) {
                lines.add(VARIABLE.matcher(line)
                        .replaceAll(found -> Matcher.quoteReplacement(value(found, values))));
            }
        }
        return String.join("\n", lines);
    }

    /** 文案裡用到、但不在 allowed 裡的變數（含大括號）。 */
    static List<String> unknownVariables(String template, List<MessageVariable> allowed) {
        List<String> placeholders = allowed.stream().map(MessageVariable::getPlaceholder).toList();
        return VARIABLE.matcher(template).results().map(MatchResult::group)
                .filter(found -> !placeholders.contains(found)).distinct().toList();
    }

    static String removeControlCharacters(String text) {
        return CONTROL_EXCEPT_NEWLINE.matcher(text).replaceAll("");
    }

    private static String value(MatchResult found, Map<MessageVariable, String> values) {
        return values.entrySet().stream()
                .filter(entry -> entry.getKey().getKey().equals(found.group(1)))
                .findFirst()
                .map(entry -> removeControlCharacters(Objects.toString(entry.getValue(), "")))
                .orElse(found.group());
    }
}
