package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.CustomerSource;
import com.petgrooming.pet_system.enums.UserRole;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
// 索引依實際查詢條件建立（日期、狀態、付款時間、會員等），ddl-auto=update 會自動補建
@Table(name = "users", indexes = {
        @Index(name = "idx_users_phone", columnList = "phone"),
        @Index(name = "idx_users_role", columnList = "role")
})
// 只更新有改到的欄位：同時有兩個請求存同一個帳號時，較舊的那份不會把停用或新密碼蓋回去
@DynamicUpdate
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false, length = 100)
    private String username;            // 登入帳號（email）

    @Column(nullable = false)
    private String password;

    // 共用平板快速切換使用者用的 4 位數 PIN 碼（加密儲存，同密碼一樣用 BCrypt）。
    // 只有員工/管理員需要設定，尚未設定過的話這裡是 null，切換清單上不會出現他們，
    // 提示要先去設定 PIN 才能被切換。
    @Column(name = "switch_pin")
    private String switchPin;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserRole role;              // ADMIN / STAFF / CUSTOMER

    @Column(length = 100)
    private String email;               // 電子郵件（選填）

    @Column(length = 20)
    private String phone;               // 電話號碼（選填）

    @Column(name = "line_user_id", unique = true, length = 64)
    private String lineUserId;          // LINE 登入對應的 userId（顧客專用，選填）

    // 員工收店內通知用的 LINE userId，跟顧客登入用的 lineUserId 分開：
    // 同一個 LINE 可以同時是會員帳號（登入 LINE 會員頁）與員工帳號的通知對象（例如老闆自己也是顧客）
    @Column(name = "notify_line_user_id", length = 64)
    private String notifyLineUserId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Builder.Default
    @Column(name = "is_active")
    private Boolean isActive = true;    // 停用的員工不能登入、不出現在經手人選單，積分紀錄保留

    // 代班美容師：只幫忙美容、不用系統，由正職開單時選為經手人記積分。
    // 帳號密碼是系統產生的佔位值，不能登入；姓名後面帶「（代班）」，所有報表直接看得出來。
    @Builder.Default
    @Column(name = "is_part_time", nullable = false, columnDefinition = "boolean default false")
    private boolean partTime = false;

    // 用環境變數的初始密碼建立的管理員為 true，登入後只能先改密碼（見 PasswordChangeInterceptor）
    @Builder.Default
    @Column(name = "must_change_password", nullable = false, columnDefinition = "boolean default false")
    private boolean mustChangePassword = false;

    // 登入憑證的版本，寫進 JWT；改密碼、重設密碼、停用時加一，之前發出的憑證立即失效（見 docs/adr/0030）
    @Builder.Default
    @Column(name = "session_version", nullable = false, columnDefinition = "int default 0")
    private int sessionVersion = 0;

    // ── 登入暴力破解防護 ─────────────────────────
    // 只用在帳密登入（LoginController.login），LINE 顧客端用 idToken 驗證，
    // 不是猜密碼，不受這個機制影響。
    @Builder.Default
    @Column(name = "failed_login_attempts", columnDefinition = "int default 0", nullable = false)
    private int failedLoginAttempts = 0;

    // 帳號被鎖定到什麼時候（null 代表沒有被鎖）。連續密碼答錯達到門檻時設定，
    // 成功登入或鎖定時間過了之後清空。
    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    // ── 會員基本資料（供店家記錄分析用，選填）───────────────────────────
    @Column
    private Integer age;                // 年齡

    @Column(length = 50)
    private String occupation;          // 職業

    @Column(name = "residence_area", length = 50)
    private String residenceArea;       // 居住區域（例如：板橋區）

    // ── 定型化契約要求蒐集的家長資料（皆選填，只需填一次）───────
    @Column(name = "mailing_address", length = 200)
    private String mailingAddress;              // 通訊地址（完整地址，與 residenceArea 用途不同，那個只是行銷分析用的粗略區域）

    @Column(name = "emergency_contact_name", length = 100)
    private String emergencyContactName;        // 緊急聯絡人姓名

    @Column(name = "emergency_contact_phone", length = 20)
    private String emergencyContactPhone;        // 緊急聯絡人電話

    @Column(name = "emergency_contact_relation", length = 50)
    private String emergencyContactRelation;      // 緊急聯絡人關係（例如：父母、配偶、朋友）

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private CustomerSource source;      // 得知本店的來源管道

    @Column(name = "profile_completed_at")
    private LocalDateTime profileCompletedAt; // 首次完成資料填寫時間

    // ── 店家後台備注會員特殊資訊 ──────────────────────────────────
    // 例：對某剪法敏感、需特別安撫、慣用付款方式等。
    // 僅後台可見，絕不回傳給任何顧客端 API（UserResponse 不含此欄位）。
    @Column(name = "admin_note", columnDefinition = "TEXT")
    private String adminNote;

    // 應當事人要求匿名化的時間；有值代表個資已清除、無法復原，只保留編號讓帳務紀錄對得起來
    @Column(name = "anonymized_at")
    private LocalDateTime anonymizedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        isActive = true;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    // ── 寵物關聯 ─────────────────────────────────────────
    @OneToMany(mappedBy = "owner", cascade = CascadeType.ALL)
    @ToString.Exclude
    @Builder.Default
    private List<Pet> pets = new ArrayList<>();

    // ── 便利方法 ──────────────────
    public boolean isAdmin()         { return role == UserRole.ADMIN; }
    public boolean isStaff()         { return role == UserRole.STAFF; }
    public boolean isCustomer()      { return role == UserRole.CUSTOMER; }
    public boolean isStaffOrAdmin()  { return isStaff() || isAdmin(); }

    /** 店內通知要發到的 LINE userId；沒綁定時是 null。 */
    public String staffNotifyLineId() {
        return notifyLineUserId == null || notifyLineUserId.isBlank() ? null : notifyLineUserId;
    }

    /** 讓這個帳號已經發出的登入憑證全部失效。 */
    public void revokeSessions() {
        sessionVersion++;
    }

    public boolean isAnonymized()    { return anonymizedAt != null; }

    /** 舊資料的 is_active 可能是 null，視為啟用。 */
    public boolean isActiveAccount() { return !Boolean.FALSE.equals(isActive); }

}
