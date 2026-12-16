package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.MessagePreviewResponse;
import com.petgrooming.pet_system.dto.MessageTemplateView;
import com.petgrooming.pet_system.dto.StoreInfo;
import com.petgrooming.pet_system.enums.MessageVariable;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.MessageTemplate;
import com.petgrooming.pet_system.repository.MessageTemplateRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 發給顧客的 LINE 通知文案：店家改過的用店家的，沒改過的用系統預設，發送時換上實際內容。 */
@Service
@RequiredArgsConstructor
public class MessageTemplateService {

    private static final List<MessageVariable> STORE_VARIABLES = List.of(
            MessageVariable.STORE_NAME, MessageVariable.ADDRESS, MessageVariable.PHONE, MessageVariable.OPENING_TIME,
            MessageVariable.CLOSING_TIME, MessageVariable.LAST_PICKUP_TIME, MessageVariable.PICKUP_HOURS);
    private static final String REMINDER_NOTICE = "預約前一天將再次傳送訊息提醒您";
    /** 操作紀錄一筆最多 500 字，文案較長時分成幾筆。 */
    private static final int LOG_PART_LENGTH = 450;

    private final MessageTemplateRepository repository;
    private final StoreProfileService storeProfileService;
    private final NotificationSettingService notificationSettingService;

    /** 組成要發出去的訊息；店家資料由這裡帶入，呼叫端只提供這則通知自己的內容。 */
    @Transactional(readOnly = true)
    public String render(NotificationType type, Map<MessageVariable, String> values) {
        Map<MessageVariable, String> all = storeValues();
        all.putAll(values);
        return MessageRenderer.render(body(type), all);
    }

    /** 可以編輯的通知（全部的顧客通知）。 */
    @Transactional(readOnly = true)
    public List<MessageTemplateView> templates() {
        return Arrays.stream(NotificationType.values()).filter(type -> !type.isForStaff()).map(type -> {
            String body = body(type);
            String defaultBody = DefaultMessages.text(type);
            return new MessageTemplateView(type, body, defaultBody, !body.equals(defaultBody),
                    notificationSettingService.isEnabled(type), allowedVariables(type), preview(type, body));
        }).toList();
    }

    /** 編輯中的文案用範例內容代入後的樣子，以及能不能儲存。 */
    @Transactional(readOnly = true)
    public MessagePreviewResponse preview(NotificationType type, String input) {
        String body = normalize(input);
        Map<MessageVariable, String> values = storeValues();
        values.put(MessageVariable.PICKUP_DEADLINE,
                PickupNotice.withinHours(storeProfileService.current().getPickupHours()));
        for (MessageVariable variable : DefaultMessages.variables(type)) {
            values.putIfAbsent(variable, variable.getSample());
        }
        return new MessagePreviewResponse(MessageRenderer.render(body, values), problem(type, body).orElse(null));
    }

    /**
     * 儲存文案；內容跟系統預設一樣時不留資料，之後系統預設調整會跟著變。
     *
     * @return 改前與改後的內容，寫操作紀錄用；沒有變動時是空的
     */
    @Transactional
    public List<String> update(NotificationType type, String input, String username) {
        String body = normalize(input);
        problem(type, body).ifPresent(message -> {
            throw new BusinessException(message);
        });
        String before = body(type);
        if (before.equals(body)) {
            return List.of();
        }
        Optional<MessageTemplate> saved = repository.findByType(type);
        if (body.equals(DefaultMessages.text(type))) {
            saved.ifPresent(repository::delete);
        } else {
            MessageTemplate template = saved.orElseGet(MessageTemplate::new);
            template.setType(type);
            template.setBody(body);
            template.setUpdatedAt(LocalDateTime.now());
            template.setUpdatedBy(username);
            repository.save(template);
        }
        return Stream.concat(logParts("改前", before).stream(), logParts("改後", body).stream()).toList();
    }

    private String body(NotificationType type) {
        return repository.findByType(type).map(MessageTemplate::getBody)
                .orElseGet(() -> DefaultMessages.text(type));
    }

    private Map<MessageVariable, String> storeValues() {
        StoreInfo store = storeProfileService.current();
        Map<MessageVariable, String> values = new EnumMap<>(MessageVariable.class);
        values.put(MessageVariable.STORE_NAME, store.getDisplayName());
        values.put(MessageVariable.ADDRESS, store.getAddress());
        values.put(MessageVariable.PHONE, store.getPhone());
        values.put(MessageVariable.OPENING_TIME, store.getOpeningTime().toString());
        values.put(MessageVariable.CLOSING_TIME, store.getClosingTime().toString());
        values.put(MessageVariable.LAST_PICKUP_TIME, store.getLastPickupTime().toString());
        values.put(MessageVariable.PICKUP_HOURS, String.valueOf(store.getPickupHours()));
        values.put(MessageVariable.REMINDER_NOTICE,
                notificationSettingService.isEnabled(NotificationType.TOMORROW_REMINDER) ? REMINDER_NOTICE : "");
        return values;
    }

    private static List<MessageVariable> allowedVariables(NotificationType type) {
        return Stream.concat(DefaultMessages.variables(type).stream(), STORE_VARIABLES.stream()).toList();
    }

    /** 瀏覽器送出的換行是 CRLF，統一成 LF；其他看不見的控制字元拿掉。 */
    private static String normalize(String input) {
        return input == null ? "" : MessageRenderer.removeControlCharacters(input.replace("\r\n", "\n")).strip();
    }

    private static Optional<String> problem(NotificationType type, String body) {
        if (body.isEmpty()) {
            return Optional.of("請填寫通知內容");
        }
        if (body.length() > MessageTemplate.MAX_LENGTH) {
            return Optional.of("通知內容最多 " + MessageTemplate.MAX_LENGTH + " 個字");
        }
        List<String> unknown = MessageRenderer.unknownVariables(body, allowedVariables(type));
        if (!unknown.isEmpty()) {
            return Optional.of("這則通知不能使用 " + String.join("、", unknown) + "，請用下方的按鈕插入變數");
        }
        String missing = DefaultMessages.required(type).stream()
                .filter(variable -> !body.contains(variable.getPlaceholder()))
                .map(variable -> variable.getPlaceholder() + "（" + variable.getLabel() + "）")
                .collect(Collectors.joining("、"));
        return missing.isEmpty() ? Optional.empty()
                : Optional.of("少了 " + missing + "，顧客會不知道要付多少、什麼時候前要付");
    }

    private static List<String> logParts(String label, String text) {
        List<String> parts = new ArrayList<>();
        for (int start = 0; start < text.length();) {
            int end = Math.min(text.length(), start + LOG_PART_LENGTH);
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) {
                end--; // 不要把一個表情符號切成兩半
            }
            parts.add(label + (start == 0 ? "：" : "（續）：") + text.substring(start, end));
            start = end;
        }
        return parts;
    }
}
