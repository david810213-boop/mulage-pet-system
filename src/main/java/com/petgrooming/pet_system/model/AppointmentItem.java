package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 預約現場開單項目（依預約編號開立訂單）。
 *
 * 使用情境：家長帶寵物到店，店員點開該筆預約（例如 AP001），
 * 依照現場實際情況新增/調整要做的服務項目，並可個別指定經手人（跟現場開單
 * WalkInOrderItem 同一套設計：經手人綁定實際員工帳號，可以先不填，
 * 之後再從「待補經手人」清單補上，補上的瞬間即建立績效紀錄）。
 *
 * 與 Appointment.selectedItems（顧客線上預約時勾選的項目）的差異：
 * selectedItems 是預約當下的「意向項目」，這裡的 AppointmentItem 才是
 * 「店員依現場情況實際確認要做的項目」，兩者可能不同（可能加購、減少）。
 * 一旦這張現場開單建立，結帳時的績效計算會改用這裡的項目 + 經手人，
 * 不再只用 selectedItems 整包算給單一 appointment.staff。
 */
@Entity
@Table(name = "appointment_items")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AppointmentItem implements AdjustablePrice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id", nullable = false)
    @ToString.Exclude
    private Appointment appointment;

    // 對應的美容項目 id
    @Column(name = "grooming_item_id")
    private Long groomingItemId;

    // 預約結帳頁加購零售商品用，跟 WalkInOrderItem 同樣設計。
    // 有值代表這筆是零售商品加購項目（不是美容服務），groomingItemId 會是 null，
    // 折扣資格判斷沿用既有「groomingItemId == null → 不可享會員折扣」的邏輯，不用額外欄位。
    @Column(name = "retail_product_id")
    private Long retailProductId;

    // 項目名稱（快照，避免項目日後改名或下架影響歷史單）
    @Column(name = "item_name", nullable = false)
    private String itemName;

    // 單價（快照）
    @Column(nullable = false)
    private int price;

    // 積分（快照，補填經手人後用於積分結算）
    @Column(nullable = false)
    @Builder.Default
    private double points = 0.0;

    // 績效分類（快照，供積分報表分類）
    @Enumerated(EnumType.STRING)
    @Column(name = "performance_category", length = 30)
    @Builder.Default
    private PerformanceCategory performanceCategory = PerformanceCategory.OTHER;

    // 經手人：綁定實際員工帳號。null = 未填寫。
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "operator_staff_id")
    @ToString.Exclude
    private User operatorStaff;

    // 第二經手人（選填）。兩位經手人時積分各拿一半，
    // 第二筆績效紀錄掛成第一筆的拆分紀錄，所以兩筆都不能再「拆給同事」。
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "operator_staff2_id")
    @ToString.Exclude
    private User operatorStaff2;

    // 是否已經把這筆的積分寫進 PerformanceRecord 了（避免同一筆項目被重複計入積分）
    @Column(name = "points_awarded", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean pointsAwarded = false;

    // 結帳前可以調整金額的範圍（開單當下從服務項目複製，見 PriceBounds）：兩個都是 null 代表固定價格
    @Column(name = "price_min")
    private Integer priceMin;

    @Column(name = "price_max")
    private Integer priceMax;

    // 零售商品的銷售美容師（銷售獎金歸屬），結帳時指定、之後可在零售報表補填，規則見 docs/adr/0024-retail-sales-bonus.md
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sold_by_id")
    @ToString.Exclude
    private User soldBy;

    // 結帳時選了「無人推薦」：跟 soldBy 為 null 的「還沒指定」分開，才看得出是漏填還是真的沒有人推薦
    @Column(name = "no_seller", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean noSeller = false;

    // 結帳當下的進貨成本；null＝功能上線前的舊單，以商品目前成本估算
    @Column(name = "retail_unit_cost")
    private Integer retailUnitCost;

    // 結帳當下的團體獎金提撥比例（%）；null＝功能上線前的舊單，不計任何獎金
    @Column(name = "retail_pool_rate")
    private Integer retailPoolRate;

    // 已結帳後單件退貨的時間；null＝沒有退貨
    @Column(name = "returned_at")
    private LocalDateTime returnedAt;

    @Column(name = "returned_by", length = 100)
    private String returnedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "return_refund_method", length = 20)
    private PaymentMethod returnRefundMethod;

    public boolean isReturned() {
        return returnedAt != null;
    }

    public boolean isOperatorFilled() {
        return operatorStaff != null;
    }
}
