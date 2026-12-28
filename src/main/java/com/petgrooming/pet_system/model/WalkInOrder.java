package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.PaymentMethod;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 現場開單（到店開單）。
 *
 * 使用情境：不同寵物有需要調理的項目時，店家現場針對這隻寵物開一張單，
 * 加入一到多個項目（含不可線上預約的調理項目）。這張單本身就是一筆「交易紀錄」，
 * 可日後拉出來補填每個項目的經手人以計算積分。
 *
 * 與既有 Transaction 的關係：
 *   既有 Transaction 綁定「一筆預約」(appointment_id NOT NULL)，用於線上預約結帳。
 *   現場開單不一定有預約、且一張單多個項目各自有經手人，資料結構不同，
 *   因此獨立成 WalkInOrder，不動既有結帳流程，避免破壞相容性。
 */
@Entity
// 索引依實際查詢條件建立（日期、狀態、付款時間、會員等），ddl-auto=update 會自動補建
@Table(name = "walk_in_orders", indexes = {
        @Index(name = "idx_walk_in_orders_paid_time", columnList = "paid, payment_time"),
        @Index(name = "idx_walk_in_orders_created_at", columnList = "created_at"),
        @Index(name = "idx_walk_in_orders_member_pet", columnList = "member_id, pet_name")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WalkInOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 關聯會員（選填：現場客可能非會員）
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id")
    @ToString.Exclude
    private User member;

    // 寵物名稱（快照，現場填寫，可不對應系統內寵物）
    @Column(name = "pet_name")
    private String petName;

    // 訂單總額（各項目 price 加總，帳面金額，不含折扣）
    @Column(name = "total_amount", nullable = false)
    @Builder.Default
    private int totalAmount = 0;

    // 實際結帳扣款金額（若用儲值金付款且套用折扣，這裡會比 totalAmount 小；
    // 其他付款方式或沒打折的話會跟 totalAmount 相同）。退款時要退這個欄位，
    // 不能直接退 totalAmount，否則折扣過的訂單會退超過實際扣款金額。
    @Column(name = "charged_amount")
    private Integer chargedAmount;

    // 尾數折讓合計，已從實收金額扣掉。null＝結帳時不適用去尾數（含這個功能上線前的舊單），
    // 明細反推折扣種類時靠它判斷當時有沒有去尾數
    @Column(name = "tail_rounding")
    private Integer tailRounding;

    // 開單人（店家 / 員工姓名，快照）
    @Column(name = "created_by", length = 100)
    private String createdBy;

    // 訂單備註
    @Column(length = 300)
    private String note;

    // ── 現場單串接結帳 ─────────────────────────────────────────────
    // 開單當下未付款；paid=true 才代表已完成結帳（跟 Appointment.paid 同樣的語意）。
    // 用 columnDefinition 給資料庫層級預設值，避免既有表加 NOT NULL 欄位時 ALTER 失敗
    // （這是先前 GroomingItem.bookable 踩過的坑，這裡直接照做避開）。
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean paid = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 20)
    private PaymentMethod paymentMethod;

    @Column(name = "payment_time")
    private LocalDateTime paymentTime;

    // 儲值金不夠時先扣光餘額、差額用 paymentMethod（現金／LINE Pay）收：這裡記扣掉的儲值金
    @Column(name = "wallet_portion", nullable = false, columnDefinition = "int default 0")
    @Builder.Default
    private int walletPortion = 0;

    /** 付款方式顯示文字；儲值金＋其他付款時寫成「儲值金 $X＋現金」。 */
    public String paymentLabel() {
        if (paymentMethod == null) {
            return null;
        }
        return walletPortion > 0
                ? "儲值金 $" + walletPortion + "＋" + paymentMethod.getDisplayName()
                : paymentMethod.getDisplayName();
    }

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    // ── 結束服務（比照預約單邏輯）────────────────────────────────────────
    @Column(name = "service_ended_done", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean serviceEndedDone = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_ended_staff_id")
    @ToString.Exclude
    private User serviceEndedStaff;

    @Column(name = "service_ended_at")
    private LocalDateTime serviceEndedAt;

    // ── 核對（比照預約單邏輯，須先結束服務才能核對，核對後才能結帳）───────
    @Column(name = "final_check_done", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean finalCheckDone = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "final_check_staff_id")
    @ToString.Exclude
    private User finalCheckStaff;

    @Column(name = "final_check_note", columnDefinition = "TEXT")
    private String finalCheckNote;

    @Column(name = "final_check_signature_image", columnDefinition = "LONGTEXT")
    private String finalCheckSignatureImage;

    @Column(name = "final_check_at")
    private LocalDateTime finalCheckAt;

    // 洗劑配方：核對時填，只給員工看，絕不回傳給顧客端 API，見 ShampooFormulaService
    @Column(name = "shampoo_formula", columnDefinition = "TEXT")
    private String shampooFormula;

    // 開單人（店家/員工帳號，用於開單當下記 CHECKIN 積分；createdBy 只有姓名快照，這裡另存帳號方便查）
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_staff_id")
    @ToString.Exclude
    private User createdByStaff;

    // 結帳當下判定是不是初體驗（第一次來店），員工 KPI 用；null＝還沒結帳，或這個欄位上線前結帳、無法判定的舊單
    @Column(name = "first_visit")
    private Boolean firstVisit;

    // 狗狗首次體驗用開關控制的期間（2026-12）結帳時記下的值，false＝暫停中；現在改由優惠規則決定，不再寫入。
    // 舊單的明細標示仍要看它，見 docs/adr/0027
    @Column(name = "dog_first_visit_discount")
    private Boolean dogFirstVisitDiscount;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Builder.Default
    private List<WalkInOrderItem> items = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    // 便利方法：加入項目並維持雙向關聯
    public void addItem(WalkInOrderItem item) {
        item.setOrder(this);
        this.items.add(item);
    }
}
