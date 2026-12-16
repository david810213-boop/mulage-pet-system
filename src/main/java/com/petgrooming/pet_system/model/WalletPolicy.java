package com.petgrooming.pet_system.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** 儲值規則（只有一筆）；還沒存過時用這裡的預設值。 */
@Entity
@Table(name = "wallet_policy")
@Getter
@Setter
public class WalletPolicy {

    public static final Long SINGLE_ID = 1L;

    @Id
    private Long id = SINGLE_ID;

    /** 顧客在 LINE 申請儲值的單筆最低金額；店家人工儲值不受限制。 */
    @Column(name = "min_top_up", nullable = false)
    private int minTopUp = 5000;
}
