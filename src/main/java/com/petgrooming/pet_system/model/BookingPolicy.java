package com.petgrooming.pet_system.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 預約與訂金規則（只有一筆）；還沒存過時用這裡的預設值：不收訂金、不限制顧客怎麼選，由店家自己打開需要的規則。
 * 金額與次數填 0 代表不啟用，見 docs/adr/0020-booking-policy.md。
 */
@Entity
@Table(name = "booking_policy")
@Getter
@Setter
public class BookingPolicy {

    public static final Long SINGLE_ID = 1L;

    @Id
    private Long id = SINGLE_ID;

    // ── 線上預約 ──

    /** 線上預約只開放「今天＋此天數」以後的日期；店員代客預約不受限制。 */
    @Column(name = "online_min_days_ahead", nullable = false)
    private int onlineMinDaysAhead = 1;

    /** 第一次來的毛孩線上只選時段，由店家到店評估後開立項目與報價。 */
    @Column(name = "first_visit_assessment", nullable = false)
    private boolean firstVisitAssessment;

    /** 週六、週日線上只能選完整套餐，不能只選單項加購。 */
    @Column(name = "weekend_packages_only", nullable = false)
    private boolean weekendPackagesOnly;

    /** 同一天多隻、其中有 17 公斤以上中長毛或長毛的狗時，線上預約的時段至少要間隔幾分鐘。 */
    @Column(name = "large_coated_gap_minutes", nullable = false)
    private int largeCoatedGapMinutes;

    // ── 訂金 ──

    /** 同一天預約兩位以上時，每位（首次大型犬除外）的訂金。 */
    @Column(name = "deposit_per_pet", nullable = false)
    private int depositPerPet;

    /** 首次體驗的大型犬，不論當天幾位都收這個金額。 */
    @Column(name = "deposit_large_dog_first_visit", nullable = false)
    private int depositLargeDogFirstVisit;

    /** 收首次大型犬訂金時，體重達到幾公斤算大型犬。 */
    @Column(name = "deposit_large_dog_min_kg", nullable = false)
    private double depositLargeDogMinKg = 23;

    /** 會員有未到紀錄後，之後每筆預約的訂金。 */
    @Column(name = "deposit_after_no_show", nullable = false)
    private int depositAfterNoShow;

    /** 錢包有儲值金的會員免付訂金。 */
    @Column(name = "deposit_wallet_exempt", nullable = false)
    private boolean depositWalletExempt = true;

    /** 預約送出後必須在幾小時內付清訂金，逾期自動取消。 */
    @Column(name = "deposit_payment_hours", nullable = false)
    private int depositPaymentHours = 24;

    // ── 取消與改期 ──

    /** 距離預約開始至少這麼多小時取消，訂金全額退還；也是已付訂金的預約可以改期的最晚時間。 */
    @Column(name = "full_refund_hours", nullable = false)
    private int fullRefundHours = 72;

    /** 距離預約開始至少這麼多小時（未達全額退款門檻）取消，退一部分；更晚取消不退。 */
    @Column(name = "partial_refund_hours", nullable = false)
    private int partialRefundHours = 24;

    /** 部分退款退訂金的百分之幾。 */
    @Column(name = "partial_refund_percent", nullable = false)
    private int partialRefundPercent = 50;

    /** 已付訂金的預約可以改期的次數；null 是不限次數。 */
    @Column(name = "max_reschedules")
    private Integer maxReschedules = 1;

    /** 儲值金會員臨時取消或未到店，從儲值金扣主要服務原價的百分之幾。 */
    @Column(name = "late_cancel_percent", nullable = false)
    private int lateCancelPercent;

    /** 預約開始前幾小時內算臨時取消。 */
    @Column(name = "late_cancel_hours", nullable = false)
    private int lateCancelHours = 24;

    /** 臨時取消扣款依哪個項目計算，只用在畫面文字。 */
    @Column(name = "late_cancel_base_name", nullable = false, length = 20)
    private String lateCancelBaseName = "主要服務";

    // ── 體型 ──

    @Column(name = "large_dog_from_kg", nullable = false)
    private double largeDogFromKg = 16;

    @Column(name = "large_cat_from_kg", nullable = false)
    private double largeCatFromKg = 5.9;

    // ── 其他 ──

    /** 附在顧客預約須知最後的補充說明，例如遲到與接回規定。 */
    @Column(name = "extra_notice", length = 1000)
    private String extraNotice;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    /** 有任何一種情況要收訂金。 */
    public boolean isDepositEnabled() {
        return depositPerPet > 0 || depositLargeDogFirstVisit > 0 || depositAfterNoShow > 0;
    }

    /** 儲值金會員臨時取消要扣款。 */
    public boolean isLateCancelChargeEnabled() {
        return lateCancelPercent > 0;
    }

    public SizeThresholds sizes() {
        return new SizeThresholds(largeDogFromKg, largeCatFromKg);
    }
}
