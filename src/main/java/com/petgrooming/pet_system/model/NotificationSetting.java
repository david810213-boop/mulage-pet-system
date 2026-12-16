package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.NotificationRecipientMode;
import com.petgrooming.pet_system.enums.NotificationType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 一種 LINE 通知的開關與收件對象。管理員沒調整過的通知不會有資料，用 NotificationType 的預設值。 */
@Entity
@Table(name = "notification_settings")
@Getter
@Setter
@NoArgsConstructor
public class NotificationSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "notification_type", nullable = false, unique = true, length = 40,
            columnDefinition = "varchar(40) not null")
    private NotificationType type;

    @Column(nullable = false)
    private boolean enabled;

    /** 顧客通知是 null（對象固定為該會員）。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_mode", length = 20, columnDefinition = "varchar(20)")
    private NotificationRecipientMode recipientMode;

    /** recipientMode 是 SELECTED 時的員工 id。 */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "notification_setting_recipients", joinColumns = @JoinColumn(name = "setting_id"))
    @Column(name = "user_id", nullable = false)
    private Set<Long> recipientUserIds = new LinkedHashSet<>();

    private LocalDateTime updatedAt;

    private String updatedBy;
}
