package com.petgrooming.pet_system.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 先保存的核對單：結束服務後店員先填好美容狀況備註與照片，家長來接時只要簽名就能完成核對、結帳。
 * 核對完成後刪除。預約單與現場單共用，以 orderType + orderId 識別。
 */
@Entity
@Table(name = "final_check_drafts",
        uniqueConstraints = @UniqueConstraint(columnNames = {"order_type", "order_id"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FinalCheckDraft {

    public static final String APPOINTMENT = "APPOINTMENT";
    public static final String WALK_IN = "WALK_IN";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_type", nullable = false, length = 20)
    private String orderType;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "shampoo_formula", columnDefinition = "TEXT")
    private String shampooFormula;

    // 照片已上傳到 Cloudinary，這裡存網址與 public_id，以「|」分隔，順序一一對應
    @Column(name = "photo_urls", columnDefinition = "TEXT")
    private String photoUrls;

    @Column(name = "photo_public_ids", columnDefinition = "TEXT")
    private String photoPublicIds;

    // 「第一次來店嗎？」先選好的答案（FirstVisitAnswer 的名稱）與貓咪上次洗澡日期，核對送出時才寫進毛孩檔案
    @Column(name = "first_visit_answer", length = 20)
    private String firstVisitAnswer;

    @Column(name = "last_bath_date")
    private LocalDate lastBathDate;

    @Column(name = "saved_by", length = 100)
    private String savedBy;

    @Column(name = "saved_at")
    private LocalDateTime savedAt;
}
