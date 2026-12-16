package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.NotificationRecipientMode;
import com.petgrooming.pet_system.enums.NotificationType;
import java.util.Set;

/**
 * 設定頁的一列。
 *
 * @param reachableNames 依目前設定實際收得到的人（已綁定 LINE）；顧客通知是空的
 */
public record NotificationSettingView(NotificationType type, boolean enabled,
                                      NotificationRecipientMode recipientMode, Set<Long> recipientUserIds,
                                      String reachableNames) {

    /** 開著卻沒有任何人收得到，畫面要提醒。 */
    public boolean isUnreachable() {
        return type.isForStaff() && enabled && reachableNames.isEmpty();
    }
}
