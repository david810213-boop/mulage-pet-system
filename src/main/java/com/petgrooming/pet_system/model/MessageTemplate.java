package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.NotificationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 店家自訂的顧客通知文案。沒有資料的通知用系統預設文字，見 docs/adr/0017-message-template.md。 */
@Entity
@Table(name = "message_template")
@Getter
@Setter
@NoArgsConstructor
public class MessageTemplate {

    public static final int MAX_LENGTH = 2000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "notification_type", nullable = false, unique = true, length = 40,
            columnDefinition = "varchar(40) not null")
    private NotificationType type;

    @Column(nullable = false, length = MAX_LENGTH)
    private String body;

    private LocalDateTime updatedAt;

    private String updatedBy;
}
