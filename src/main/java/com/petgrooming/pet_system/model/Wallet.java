package com.petgrooming.pet_system.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 顧客錢包
 * - 一個顧客對應一個錢包（One-to-One with User）
 * - 記錄餘額、會員卡等級、開卡日期
 * - 會員名下所有寵物共用同一個錢包
 */
@Entity
@Table(name = "wallets")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Wallet {

    /** 沒有會員卡時的等級代碼。 */
    public static final String NO_CARD = "NONE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 一個顧客只有一個錢包
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    @ToString.Exclude
    private User user;

    // 目前餘額（單位：元，不使用浮點數避免精度問題）
    @Column(nullable = false)
    @Builder.Default
    private Integer balance = 0;

    /** 會員卡等級代碼（MemberTier.code）；折扣與是否有效由 MemberTiers 依店家設定判斷。 */
    @Column(name = "card_tier", nullable = false, length = 20)
    @Builder.Default
    private String cardTier = NO_CARD;

    // 開卡日期（取得或續用目前等級的那一天）
    @Column(name = "card_activated_at")
    private LocalDate cardActivatedAt;

    // 會員資格到期日；沒有期限的等級是 null
    @Column(name = "card_expires_at")
    private LocalDate cardExpiresAt;

    // 最後異動時間
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public boolean hasCard() {
        return cardTier != null && !NO_CARD.equals(cardTier);
    }
}
