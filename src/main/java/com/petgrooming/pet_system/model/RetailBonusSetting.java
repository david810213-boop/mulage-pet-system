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

/** 零售商品回購提撥到團體獎金池的比例（%）。只有一列（單例設定），管理員在零售報表頁修改。 */
@Entity
@Table(name = "retail_bonus_settings")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RetailBonusSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "pool_rate_percent", nullable = false, columnDefinition = "int default 0")
    private int poolRatePercent;

    private LocalDateTime updatedAt;

    private String updatedBy;
}
