package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.PaymentMethod;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
// 索引依實際查詢條件建立（日期、狀態、付款時間、會員等），ddl-auto=update 會自動補建
@Table(name = "transactions", indexes = {
        @Index(name = "idx_transactions_paid_time", columnList = "paid, payment_time")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 關聯到哪一筆預約
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id", nullable = false)
    @ToString.Exclude
    private Appointment appointment;

    // 關聯到哪個使用者
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    @ToString.Exclude
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentMethod paymentMethod;    // CASH / CREDIT_CARD / LINE_PAY

    @Column(nullable = false)
    private int baseAmount;                 // 結帳前原始金額

    @Column(nullable = false)
    private int finalAmount;                // 含手續費 / 折扣後的實付金額

    @Column(nullable = false)
    @Builder.Default
    private boolean paid = false;

    private LocalDateTime paymentTime;      // 付款時間（付款後才填入）

    private String handledBy;

    // 結帳時折抵的預約訂金（訂金於預約前已匯款收取）。finalAmount 仍是這次服務的完整金額，
    // 營收報表照舊累計；當下實際向顧客收取的是 finalAmount - depositApplied。
    @Column(name = "deposit_applied", nullable = false, columnDefinition = "int default 0")
    @Builder.Default
    private int depositApplied = 0;

    // 儲值金不夠時先扣光餘額、差額用 paymentMethod（現金／LINE Pay）收：這裡記扣掉的儲值金
    @Column(name = "wallet_portion", nullable = false, columnDefinition = "int default 0")
    @Builder.Default
    private int walletPortion = 0;

    // 尾數折讓合計，已從實收金額扣掉。null＝結帳時不適用去尾數（含這個功能上線前的舊單），
    // 明細反推折扣種類時靠它判斷當時有沒有去尾數
    @Column(name = "tail_rounding")
    private Integer tailRounding;

    /** 付款方式顯示文字；儲值金＋其他付款時寫成「儲值金 $X＋現金」。 */
    public String paymentLabel() {
        if (paymentMethod == null) {
            return null;
        }
        return walletPortion > 0
                ? "儲值金 $" + walletPortion + "＋" + paymentMethod.getDisplayName()
                : paymentMethod.getDisplayName();
    }

    /** 結帳當下實際向顧客收取（或從儲值金扣除）的金額。 */
    public int collectedAmount() {
        return Math.max(0, finalAmount - depositApplied);
    }              // 經手人（對應原本 staffName）
}