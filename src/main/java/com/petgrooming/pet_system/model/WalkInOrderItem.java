package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 現場開單的單一項目。
 *
 * 經手人（operatorStaff）綁定實際員工帳號（User），而非自由輸入文字，
 * 這樣選定後才能直接寫進既有的績效系統（PerformanceRecord），而不是自成一套、
 * 無法跟員工月結算對上的積分。
 *
 * operatorStaff 為 null 代表「未填寫」，開單當下可以先不指定是誰做的，
 * 之後再從待補清單選人補上，補上的瞬間就會建立一筆績效紀錄。
 *
 * 注意：資料庫裡可能還留有一欄已不再使用的 varchar `operator`（早期自由輸入文字版本），
 * 不影響功能，可以手動下 SQL 刪除：
 *   ALTER TABLE walk_in_order_items DROP COLUMN operator;
 */
@Entity
@Table(name = "walk_in_order_items")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WalkInOrderItem implements AdjustablePrice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    @ToString.Exclude
    private WalkInOrder order;

    // 對應的美容項目 id（可為 null，若是完全自訂的臨時項目）
    @Column(name = "grooming_item_id")
    private Long groomingItemId;

    // 對應的零售商品 id（可為 null）。有值代表這一列是零售商品加購，
    // 不是美容服務項目——不計積分、不用經手人、不參與折扣，結帳時會扣這個商品的庫存。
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

    // 折扣資格快照（開單當下從 GroomingItem 複製），供結帳計算與消費明細顯示，
    // 比照 price/points 的快照做法，避免項目日後改設定影響到已經開好的舊單。
    @Column(name = "discount_eligible", nullable = false, columnDefinition = "boolean default true")
    @Builder.Default
    private boolean discountEligible = true;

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

