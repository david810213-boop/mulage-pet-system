package com.petgrooming.pet_system.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 手機版閒置多久後詢問「現在是誰在操作？」。只有一列（單例設定），管理員在手機版「更多」調整。 */
@Entity
@Table(name = "switch_reminder_settings")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SwitchReminderSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 分鐘數，0 表示不詢問。 */
    @Column(nullable = false, columnDefinition = "int default 5")
    private int idleMinutes;

    private LocalDateTime updatedAt;

    private String updatedBy;
}
