package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.DepositRefundStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@Entity
// 索引依實際查詢條件建立（日期、狀態、付款時間、會員等），ddl-auto=update 會自動補建
@Table(name = "appointments", indexes = {
        @Index(name = "idx_appointments_date", columnList = "date"),
        @Index(name = "idx_appointments_status_date", columnList = "status, date"),
        @Index(name = "idx_appointments_user_pet", columnList = "user_id, pet_name")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;                    // 預約唯一識別碼

    // 預約歸屬的使用者
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    @ToString.Exclude
    private User user;

    @Column(nullable = false)
    private String petName;             // 寵物名稱

    @Column(nullable = false)
    private String petType;             // DOG / CAT / 其他

    @Column(nullable = false)
    private LocalDate date;             // 預約日期

    @Column(nullable = false)
    private LocalTime startTime;        // 開始時間

    @Column(nullable = false)
    private LocalTime endTime;          // 結束時間

    // FetchType 改為 EAGER：確保撈預約單時，一併把美容項目撈出來顯示在前端
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "appointment_grooming_items", 
        joinColumns = @JoinColumn(name = "appointment_id"),          // 對應 appointments 表的 id
        inverseJoinColumns = @JoinColumn(name = "grooming_item_id")  // 對應 grooming_items 表的 id
    )
    private List<GroomingItem> selectedItems; // 選擇的動態美容項目實體清單

    @Column(nullable = false)
    private int totalAmount;            // 總金額（建立時自動計算）

    @Column(nullable = false)
    @Builder.Default
    private boolean paid = false;       // 是否已付款

    // 負責美容的員工（STAFF），結帳後自動計算績效用
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_id")
    @ToString.Exclude
    private User staff;

    // ── 店家確認最後時間 ─────────────────────────────────────────
    // 顧客送出預約後為 PENDING_CONFIRM，店家確認並敲定實際時間後填入 confirmedTime 並轉 CONFIRMED
    @Column(name = "confirmed_time")
    private LocalDateTime confirmedTime;

    // ── 預約備注（雙可見性）───────────────────────────────────────
    // 店家內部備注：例如「耳朵加強去油」「造型需求」。絕不回傳給顧客端 API。
    @Column(name = "internal_note", columnDefinition = "TEXT")
    private String internalNote;

    // 洗劑配方：核對時填，只給員工看，絕不回傳給顧客端 API，見 ShampooFormulaService
    @Column(name = "shampoo_formula", columnDefinition = "TEXT")
    private String shampooFormula;

    // 會員可見備注：店家想傳達給會員的訊息。會出現在 /api/appointments/my。
    @Column(name = "member_note", columnDefinition = "TEXT")
    private String memberNote;

    // ── 取消預約相關 ─────────────────────────────────────────────────────
    // 存成 VARCHAR（見 docs/adr/0006-varchar-enum.md）；既有資料表的原生 ENUM 欄位由 V19 遷移改型別
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, columnDefinition = "varchar(30) not null default 'CONFIRMED'")
    @Builder.Default
    private AppointmentStatus status = AppointmentStatus.CONFIRMED;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    /** 儲值金會員臨時取消或未到店時，店員從儲值金扣的金額；沒有扣為 null。 */
    @Column(name = "late_cancel_charge")
    private Integer lateCancelCharge;

    /** 取消帶來的收入：沒收的訂金（匯款收的）＋臨時取消從儲值金扣的金額。 */
    public int cancellationIncome() {
        return depositForfeitedAmount + (lateCancelCharge != null ? lateCancelCharge : 0);
    }

    /** 店員取消時標記顧客未到、且沒有事先告知；之後的預約是否收訂金見 BookingPolicy.depositAfterNoShow。 */
    @Column(name = "no_show", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean noShow = false;

    // 記錄由誰取消（顯示用文字，例如「會員自行取消」「員工：王小美」）
    @Column(name = "cancelled_by")
    private String cancelledBy;

    // ── 定型化契約簽署紀錄 ───────────────────────────────────────────────
    // 顧客自己預約前必須詳閱契約，並在簽名板上親筆簽名，才能送出；員工代客預約不簽，以下欄位都是 null
    @Column(name = "contract_signature_image", columnDefinition = "LONGTEXT")
    private String contractSignatureImage;   // 手寫簽名圖片（base64 PNG dataURL）

    @Column(name = "contract_agreed_at")
    private LocalDateTime contractAgreedAt;

    // 簽署的契約版本（null＝2026-10-02 之前的舊版）
    @Column(name = "contract_version", length = 20)
    private String contractVersion;

    // 契約第二十一條影像使用——顧客另外勾選同意才可分享美容照片（預設不同意）
    @Column(name = "photo_share_consent", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean photoShareConsent = false;

    // Google 日曆串接——這筆預約同步到店家共用日曆之後，
    // Google 那邊回傳的事件 ID 存在這裡，之後要更新/刪除這個日曆事件時要用。
    // null 代表還沒同步過（可能是日曆功能還沒設定好，或這筆預約還在「待確認」
    // 狀態，只有轉成「已確認」才會同步——待確認的預約時間可能還會變動，
    // 沒必要提早佔用店家日曆版面）。
    @Column(name = "google_calendar_event_id")
    private String googleCalendarEventId;

    // ── 結束服務（完成美容施作，通知家長來接）───────────────────────────────
    // 服務項目全部做完、可以請家長來店接寵物時，店員點「結束服務」：
    // 記錄完成積分給操作者、發送 LINE 通知家長，狀態仍維持「進行中」不變。
    // 核對（final-check）強制要求已先完成這一步，才能進行。
    // 注意（ddl-auto 陷阱）：這是新增到「既有 appointments 資料表」的 NOT NULL 欄位，
    // 若只寫 nullable=false 沒給資料庫層級預設值，既有列會因無值可填導致 ALTER TABLE 失敗
    // （沿用 GroomingItem.bookable 欄位同樣的處理方式）。
    @Column(name = "service_ended_done", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean serviceEndedDone = false;

    // 負責結束服務的員工（COMPLETE 積分記給這位）
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_ended_staff_id")
    @ToString.Exclude
    private User serviceEndedStaff;

    @Column(name = "service_ended_at")
    private LocalDateTime serviceEndedAt;

    // ── 進行中核對（接待送出）相關紀錄 ─────────────────────────────────────
    // 店員從「進行中」的預約選擇核對：記錄本次美容狀況備註 + 家長現場簽名確認，
    // 核對完成才能進入結帳；同時把該店員記為「接待送出」積分。
    @Column(name = "final_check_done", nullable = false)
    @Builder.Default
    private boolean finalCheckDone = false;

    // 負責核對送出的員工
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "final_check_staff_id")
    @ToString.Exclude
    private User finalCheckStaff;

    // 本次美容狀況備註（同時會另存一筆到 PetGroomingNote 累積毛孩歷史）
    @Column(name = "final_check_note", columnDefinition = "TEXT")
    private String finalCheckNote;

    // 家長核對後的現場簽名（base64 PNG dataURL）
    @Column(name = "final_check_signature_image", columnDefinition = "LONGTEXT")
    private String finalCheckSignatureImage;

    @Column(name = "final_check_at")
    private LocalDateTime finalCheckAt;

    // ── 現場開單（依預約編號開立訂單）─────────────────────────────────────
    // 家長到店後，店員依現場情況確認/調整服務項目，確認後才能「開始服務」。
    @Column(name = "checkin_order_confirmed", nullable = false)
    @Builder.Default
    private boolean checkinOrderConfirmed = false;

    // ── LINE 自動推播 ───────────────────────────────────────────
    // 前一日 19:00 排程提醒是否已發送過，避免排程重跑（例如當天重新部署）造成重複推播。
    // 用 columnDefinition 給資料庫層級預設值，避免既有表加 NOT NULL 欄位時 ALTER 失敗
    // （沿用 GroomingItem.bookable / Appointment.serviceEndedDone 同樣的處理方式）。
    @Column(name = "reminder_sent", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean reminderSent = false;

    // ── 初次預約只選時段 ─────────────────
    // 這隻毛孩第一次來（沒有已付款紀錄）時，顧客不選服務項目，到店後由店員依
    // 現場狀況在「到店開單」開立項目、現場報價。預約金額先記 0。
    @Column(name = "first_visit_assessment", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean firstVisitAssessment = false;

    // ── 預約訂金（規則見 BookingDepositService）──────────────────────────
    // 同一會員同一天的有效預約合起來計算訂金，每筆記自己的份額，部分取消、退款、結帳折抵都逐筆處理。
    @Column(name = "deposit_share", nullable = false, columnDefinition = "int default 0")
    @Builder.Default
    private int depositShare = 0;

    // 已收到、分配到這筆預約的訂金（可能大於份額：同日其他預約取消後，剩下的訂金保留到結帳折抵）
    @Column(name = "deposit_paid", nullable = false, columnDefinition = "int default 0")
    @Builder.Default
    private int depositPaid = 0;

    // 建立預約當下判斷：首次體驗的大型犬（之後重新計算份額不用再查消費紀錄與體重）
    @Column(name = "deposit_large_first_visit", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean depositLargeFirstVisit = false;

    // 建立預約當下判斷：會員已經有未到紀錄（之後清除紀錄或再次未到，不影響已經送出的預約）
    @Column(name = "deposit_after_no_show", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean depositAfterNoShow = false;

    // 待付訂金的付款期限，逾期由排程自動取消
    @Column(name = "deposit_due_at")
    private LocalDateTime depositDueAt;

    // 店員免收這一天的訂金（原因記在操作紀錄）
    @Column(name = "deposit_waived", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean depositWaived = false;

    // 結帳時折抵的訂金
    @Column(name = "deposit_applied", nullable = false, columnDefinition = "int default 0")
    @Builder.Default
    private int depositApplied = 0;

    // 取消或結帳後應退還顧客的訂金，與沒收（不退）的部分
    @Column(name = "deposit_refund_amount", nullable = false, columnDefinition = "int default 0")
    @Builder.Default
    private int depositRefundAmount = 0;

    @Column(name = "deposit_forfeited_amount", nullable = false, columnDefinition = "int default 0")
    @Builder.Default
    private int depositForfeitedAmount = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "deposit_refund_status", nullable = false, length = 20,
            columnDefinition = "varchar(20) not null default 'NONE'")
    @Builder.Default
    private DepositRefundStatus depositRefundStatus = DepositRefundStatus.NONE;

    @Column(name = "deposit_refunded_at")
    private LocalDateTime depositRefundedAt;

    // 顧客在 LIFF 勾選已閱讀《預約須知｜訂金及取消規範》的時間
    @Column(name = "deposit_notice_agreed_at")
    private LocalDateTime depositNoticeAgreedAt;

    // ── 改期 ─────────────────────────────────────────────────────────
    @Column(name = "reschedule_count", nullable = false, columnDefinition = "int default 0")
    @Builder.Default
    private int rescheduleCount = 0;

    // 最近一次改期前的原時段（顯示用，例如「11/20 12:00 改期」）
    @Column(name = "rescheduled_from", length = 40)
    private String rescheduledFrom;

    // 代客預約時建立這筆預約的員工；null＝顧客自己預約。操作紀錄只留 60 天，KPI 要能查更久，所以存在預約上
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booked_by_staff_id")
    @ToString.Exclude
    private User bookedByStaff;

    // 建立這筆預約的時間，代客預約 KPI 依這個時間統計（date 是客人要來的日期）
    @Column(name = "booked_at")
    private LocalDateTime bookedAt;

    // 結帳當下判定是不是初體驗（第一次來店），員工 KPI 用；null＝還沒結帳，或這個欄位上線前結帳、無法判定的舊單
    @Column(name = "first_visit")
    private Boolean firstVisit;

    // 狗狗首次體驗用開關控制的期間（2026-12）結帳時記下的值，false＝暫停中；現在改由優惠規則決定，不再寫入。
    // 舊單的明細標示仍要看它，見 docs/adr/0027
    @Column(name = "dog_first_visit_discount")
    private Boolean dogFirstVisitDiscount;

    /** 這筆預約還保留著、尚未折抵或退還的訂金。 */
    public int depositCredit() {
        return Math.max(0, depositPaid - depositApplied - depositRefundAmount - depositForfeitedAmount);
    }

    public boolean isAwaitingDeposit() {
        return status == AppointmentStatus.AWAITING_DEPOSIT;
    }

    public boolean isCancelled() {
        return status == AppointmentStatus.CANCELLED;
    }
}