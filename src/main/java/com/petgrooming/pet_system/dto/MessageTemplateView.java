package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.MessageVariable;
import com.petgrooming.pet_system.enums.NotificationType;
import java.util.List;

/**
 * 「通知文案」頁的一則通知。
 *
 * @param customized 店家改過，跟系統預設不同
 * @param enabled    在「LINE 通知設定」是否開啟
 */
public record MessageTemplateView(NotificationType type, String body, String defaultBody, boolean customized,
                                  boolean enabled, List<MessageVariable> variables,
                                  MessagePreviewResponse preview) {
}
