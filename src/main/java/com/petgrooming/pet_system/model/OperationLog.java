package com.petgrooming.pet_system.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

// 操作紀錄（僅供 ADMIN 查看）：記錄誰在什麼時候對什麼資料做了什麼操作
// 保留 60 天，由排程自動清除超過期限的舊紀錄
@Entity
// 索引依實際查詢條件建立（日期、狀態、付款時間、會員等），ddl-auto=update 會自動補建
@Table(name = "operation_logs", indexes = {
        @Index(name = "idx_operation_logs_created_at", columnList = "created_at"),
        @Index(name = "idx_operation_logs_category_created", columnList = "category, created_at")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OperationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_username", length = 100)
    private String actorUsername;      // 操作人帳號

    @Column(name = "actor_name", length = 100)
    private String actorName;          // 操作人姓名（快照，避免之後帳號改名查不到當時是誰）

    @Column(name = "actor_role", length = 20)
    private String actorRole;          // 操作人角色（ADMIN / STAFF / CUSTOMER）

    @Column(name = "category", length = 30)
    private String category;           // 分類：APPOINTMENT / WALLET / WALKIN / PERFORMANCE / CUSTOMER / AUTH

    @Column(name = "action", length = 50)
    private String action;             // 動作：CONFIRM / CANCEL / CHECKOUT / SPLIT_POINTS ... 等

    @Column(name = "target_desc", length = 255)
    private String targetDesc;         // 操作對象描述，例如 "預約 #AP012"、"會員 user@pet.com"

    @Column(name = "detail", length = 500)
    private String detail;             // 補充說明，例如金額、備註內容摘要

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    // ── 中文顯示用（衍生欄位，不存資料庫）──────────────────────────────
    // 操作紀錄要能讓人一眼看懂做了什麼，身分/分類/動作全部轉中文顯示，
    // 對照不到的字（例如以後新增分類忘記補翻譯）就照原樣顯示，不會噴錯或空白。
    private static final Map<String, String> ROLE_LABELS = Map.of(
            "ADMIN", "管理員",
            "STAFF", "員工",
            "CUSTOMER", "會員"
    );

    private static final Map<String, String> CATEGORY_LABELS = Map.ofEntries(
            Map.entry("APPOINTMENT", "預約"),
            Map.entry("WALLET", "會員錢包"),
            Map.entry("WALKIN", "現場開單"),
            Map.entry("RETAIL", "零售商品"),
            Map.entry("SUPPLY", "店用洗劑"),
            Map.entry("PERFORMANCE", "績效"),
            Map.entry("CUSTOMER", "會員資料"),
            Map.entry("AUTH", "帳號登入"),
            Map.entry("SETTING", "系統設定")
    );

    private static final Map<String, String> ACTION_LABELS = Map.ofEntries(
            // 預約
            Map.entry("BOOK", "建立預約"),
            Map.entry("STAFF_BOOK", "代客預約"),
            Map.entry("ONLINE_BOOKING_ON", "開放線上預約"),
            Map.entry("ONLINE_BOOKING_OFF", "暫停線上預約"),
            Map.entry("UPDATE_NOTIFICATION", "更新 LINE 通知設定"),
            Map.entry("UPDATE_MESSAGE_TEMPLATE", "更新通知文案"),
            Map.entry("CREATE_PRICE_SHEET", "新增品種價目表"),
            Map.entry("UPDATE_PRICE_SHEET", "更新品種價目表"),
            Map.entry("DELETE_PRICE_SHEET", "刪除品種價目表"),
            Map.entry("IMPORT_PRICE_SHEET", "匯入品種價目表"),
            Map.entry("ADJUST_PRICE", "調整項目金額"),
            Map.entry("CREATE_MEMBER_TIER", "新增會員卡等級"),
            Map.entry("UPDATE_MEMBER_TIER", "更新會員卡等級"),
            Map.entry("UPDATE_BOOKING_POLICY", "更新預約與訂金規則"),
            Map.entry("CREATE_CONTRACT", "新增契約版本"),
            Map.entry("CREATE_DISCOUNT_RULE", "新增優惠"),
            Map.entry("UPDATE_DISCOUNT_RULE", "更新優惠"),
            Map.entry("END_DISCOUNT_RULE", "結束優惠"),
            Map.entry("DELETE_DISCOUNT_RULE", "刪除優惠"),
            Map.entry("CLEAR_NO_SHOWS", "清除未到紀錄"),
            Map.entry("DELETE_MEMBER_TIER", "刪除會員卡等級"),
            Map.entry("UPDATE_MIN_TOP_UP", "更新最低儲值金額"),
            Map.entry("FIRST_VISIT_CONFIRM_ON", "開啟首次體驗確認"),
            Map.entry("TAIL_ROUNDING_ON", "開啟折扣去尾數"),
            Map.entry("TAIL_ROUNDING_OFF", "關閉折扣去尾數"),
            Map.entry("FIRST_VISIT_CONFIRM_OFF", "關閉首次體驗確認"),
            Map.entry("DOG_FIRST_VISIT_DISCOUNT_ON", "恢復狗狗首次體驗優惠"),
            Map.entry("DOG_FIRST_VISIT_DISCOUNT_OFF", "暫停狗狗首次體驗優惠"),
            Map.entry("CANCEL", "取消預約"),
            Map.entry("CANCEL_WALKIN", "取消現場單"),
            Map.entry("CONFIRM", "確認預約"),
            Map.entry("CHECKIN_ORDER", "現場開單（依預約）"),
            Map.entry("START", "開始服務"),
            Map.entry("END_SERVICE", "結束服務"),
            Map.entry("FILL_OPERATOR", "填寫經手人"),
            Map.entry("FINAL_CHECK", "核對結果"),
            Map.entry("CHECKOUT", "結帳"),
            Map.entry("REFUND", "退款"),
            Map.entry("CONFIRM_WIRE_TRANSFER", "確認匯款收款"),
            Map.entry("RESCHEDULE", "預約改期"),
            Map.entry("DEPOSIT_CONFIRM", "確認訂金入帳"),
            Map.entry("DEPOSIT_REJECT", "駁回訂金匯款"),
            Map.entry("DEPOSIT_WAIVE", "免收訂金"),
            Map.entry("DEPOSIT_REFUNDED", "訂金退款完成"),
            Map.entry("DEPOSIT_SUBMIT", "回報訂金匯款"),
            Map.entry("SET_CLOSED_DATE", "設定公休日"),
            Map.entry("UNSET_CLOSED_DATE", "取消公休日"),
            Map.entry("UPDATE_WEEKLY_CLOSURE", "更新固定公休星期"),
            Map.entry("SET_SLOT_CAPACITY", "調整時段名額"),
            Map.entry("SET_DEFAULT_SLOT_CAPACITY", "調整預設時段容量範本"),
            Map.entry("UPDATE_BANK_ACCOUNT", "更新匯款帳號"),
            Map.entry("UPDATE_BANK_ACCOUNT_QR", "更新收款 QR Code"),
            Map.entry("UPDATE_COMPANY_SIGNATURE", "更新乙方簽名檔"),
            // 現場開單
            Map.entry("CREATE", "建立現場單"),
            // 零售商品
            Map.entry("CREATE_RETAIL_PRODUCT", "新增商品"),
            Map.entry("UPDATE_RETAIL_PRODUCT", "更新商品"),
            Map.entry("ADJUST_RETAIL_STOCK", "調整庫存"),
            Map.entry("DELETE_RETAIL_PRODUCT", "下架商品"),
            // 店用洗劑
            Map.entry("CREATE_SUPPLY", "新增洗劑品項"),
            Map.entry("UPDATE_SUPPLY", "更新洗劑品項"),
            Map.entry("RESTOCK_SUPPLY", "洗劑進貨"),
            Map.entry("USE_SUPPLY", "洗劑領用"),
            Map.entry("DELETE_SUPPLY", "下架洗劑品項"),
            // 績效
            Map.entry("SETTLE", "結算績效"),
            Map.entry("CANCEL_SETTLE", "取消結算"),
            Map.entry("SPLIT_POINTS", "積分拆分"),
            Map.entry("CREATE_BONUS_TIER", "新增獎勵金級距"),
            Map.entry("UPDATE_BONUS_TIER", "更新獎勵金級距"),
            Map.entry("DELETE_BONUS_TIER", "刪除獎勵金級距"),
            // 會員資料
            Map.entry("ADD_PET", "新增毛孩"),
            Map.entry("FIRST_VISIT_CONFIRMED", "確認第一次來店"),
            Map.entry("MARK_VISITED_BEFORE", "標記老客戶"),
            Map.entry("UNMARK_VISITED_BEFORE", "取消老客戶標記"),
            Map.entry("SET_COAT_TYPE", "設定毛長"),
            Map.entry("SET_NOTE", "設定備註"),
            Map.entry("UPDATE_PROFILE", "更新個人資料"),
            Map.entry("ANONYMIZE_MEMBER", "會員匿名化"),
            Map.entry("EXPORT_ALL_DATA", "匯出全店資料"),
            Map.entry("UPLOAD_PET_PHOTO", "上傳毛孩照片"),
            Map.entry("UPLOAD_GROOMING_NOTE_PHOTO", "上傳美容紀錄照片"),
            // 會員錢包
            Map.entry("DEPOSIT", "儲值扣款"),
            Map.entry("TOPUP_REQUEST", "申請儲值"),
            Map.entry("TOPUP_CONFIRM", "確認儲值"),
            Map.entry("TOPUP_REJECT", "駁回儲值"),
            // 帳號登入
            Map.entry("LOGIN", "登入"),
            Map.entry("LOGOUT", "登出"),
            Map.entry("CHANGE_PASSWORD", "修改密碼"),
            Map.entry("CREATE_STAFF", "新增員工帳號"),
            Map.entry("SET_SWITCH_PIN", "設定切換 PIN 碼"),
            Map.entry("BIND_LINE", "綁定 LINE 帳號"),
            Map.entry("SWITCH_USER", "切換使用者")
    );

    public String getActorRoleLabel() {
        return actorRole != null ? ROLE_LABELS.getOrDefault(actorRole, actorRole) : "—";
    }

    public String getCategoryLabel() {
        return category != null ? CATEGORY_LABELS.getOrDefault(category, category) : "—";
    }

    public String getActionLabel() {
        return action != null ? ACTION_LABELS.getOrDefault(action, action) : "—";
    }
}
