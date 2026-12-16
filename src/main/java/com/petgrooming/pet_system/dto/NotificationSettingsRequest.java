package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.NotificationRecipientMode;
import com.petgrooming.pet_system.enums.NotificationType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 「LINE 通知設定」頁一次送出的所有通知。 */
@Data
public class NotificationSettingsRequest {

    @Valid
    private List<Row> rows = new ArrayList<>();

    @Data
    public static class Row {

        @NotNull
        private NotificationType type;

        private boolean enabled;

        /** 顧客通知不會帶這個欄位。 */
        private NotificationRecipientMode recipientMode;

        private List<Long> recipientUserIds = new ArrayList<>();
    }
}
