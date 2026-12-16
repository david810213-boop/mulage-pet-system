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

/** 首次體驗優惠要不要由店員在核對時確認資格。只有一列（單例設定），管理員在後台首頁切換。 */
@Entity
@Table(name = "first_visit_confirm_settings")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FirstVisitConfirmSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "bit(1) default 0")
    private boolean enabled;

    private LocalDateTime updatedAt;

    private String updatedBy;
}
