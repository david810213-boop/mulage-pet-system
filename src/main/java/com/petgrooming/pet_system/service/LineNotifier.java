package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.MessageVariable;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.notification.LineMessagingService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 依「LINE 通知設定」的開關與對象發送。業務流程的自動通知一律從這裡發，不要直接呼叫 LineMessagingService，
 * 否則店家關掉的通知還是會送出。推播失敗由 LineMessagingService 處理，不影響業務流程。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LineNotifier {

    private final NotificationSettingService settings;
    private final MessageTemplateService templates;
    private final LineMessagingService lineMessagingService;

    /** 文字用店家在「通知文案」設定的內容，values 是要代入的變數。 */
    public void toCustomer(NotificationType type, User customer, Map<MessageVariable, String> values) {
        if (customer != null && settings.isEnabled(type)) {
            lineMessagingService.pushText(customer.getLineUserId(), templates.render(type, values));
        }
    }

    /** @return 發給幾位 */
    public int toStaff(NotificationType type, String text) {
        List<User> recipients = settings.staffRecipients(type);
        recipients.forEach(u -> lineMessagingService.pushText(u.staffNotifyLineId(), text));
        log.info("[LINE通知] {} 發給 {} 位", type, recipients.size());
        return recipients.size();
    }
}
