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

/** 狗狗首次體驗 9 折目前有沒有提供。只有一列（單例設定），管理員在後台首頁切換。 */
@Entity
@Table(name = "dog_first_visit_discount_settings")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DogFirstVisitDiscountSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "bit(1) default 1")
    private boolean enabled;

    private LocalDateTime updatedAt;

    private String updatedBy;
}
