package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.SignatureKind;
import com.petgrooming.pet_system.utils.Sha256;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * 簽名留存：誰、什麼時候、簽了哪個版本、由誰的帳號操作。只能新增，沒有 setter、欄位也不允許更新。
 *
 * 預約與現場單上原本就有簽名圖片，但退款會清空、改資料也不會留下痕跡，不能當成證據，所以另外存一份。
 * 設計見 docs/adr/0013-signature-records.md。
 */
@Entity
@Table(name = "signature_records", indexes = {
        @Index(name = "idx_signature_records_order", columnList = "order_type, order_id"),
        @Index(name = "idx_signature_records_member", columnList = "member_id")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SignatureRecord {

    public static final String ORDER_APPOINTMENT = "APPOINTMENT";
    public static final String ORDER_WALK_IN = "WALK_IN";

    private static final DateTimeFormatter EVIDENCE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 存成 VARCHAR（見 docs/adr/0006-varchar-enum.md）
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20, columnDefinition = "varchar(20) not null")
    private SignatureKind kind;

    @Column(name = "order_type", nullable = false, updatable = false, length = 20)
    private String orderType;

    @Column(name = "order_id", nullable = false, updatable = false)
    private Long orderId;

    /** 只用來找出某位會員的簽名（匯入資料過戶、匿名化），不是證據內容，也不設外鍵。非會員單為 null。 */
    @Column(name = "member_id", updatable = false)
    private Long memberId;

    @Column(name = "signer_name", updatable = false, length = 100)
    private String signerName;

    @Column(name = "signed_at", nullable = false, updatable = false)
    private LocalDateTime signedAt;

    /** 契約版本；核對簽名記這筆預約當初簽的契約版本，現場單沒有契約為 null。 */
    @Column(name = "document_version", updatable = false, length = 40)
    private String documentVersion;

    /** 簽名當下文件內容的 SHA-256：契約全文，或核對單的美容狀況備註。 */
    @Column(name = "document_sha256", updatable = false, length = 64)
    private String documentSha256;

    @Column(name = "signature_image", nullable = false, updatable = false, columnDefinition = "LONGTEXT")
    private String signatureImage;

    /** 送出簽名的登入帳號：顧客自己在 LINE 簽是顧客帳號，在店裡簽是操作平板的店員帳號。 */
    @Column(name = "operator_username", updatable = false, length = 100)
    private String operatorUsername;

    @Column(name = "operator_name", updatable = false, length = 100)
    private String operatorName;

    @Column(name = "evidence_sha256", nullable = false, updatable = false, length = 64)
    private String evidenceSha256;

    @Builder
    private SignatureRecord(SignatureKind kind, String orderType, Long orderId, Long memberId, String signerName,
                            LocalDateTime signedAt, String documentVersion, String documentSha256,
                            String signatureImage, String operatorUsername, String operatorName) {
        this.kind = kind;
        this.orderType = orderType;
        this.orderId = orderId;
        this.memberId = memberId;
        this.signerName = signerName;
        this.signedAt = signedAt.truncatedTo(ChronoUnit.SECONDS);
        this.documentVersion = documentVersion;
        this.documentSha256 = documentSha256;
        this.signatureImage = signatureImage;
        this.operatorUsername = operatorUsername;
        this.operatorName = operatorName;
        this.evidenceSha256 = computeEvidence();
    }

    /** 重新計算雜湊跟存檔時的比對，不一致代表有人繞過系統直接改了資料庫。 */
    public boolean isIntact() {
        return computeEvidence().equals(evidenceSha256);
    }

    public String orderCode() {
        return ORDER_APPOINTMENT.equals(orderType) ? "AP" + String.format("%03d", orderId) : "現場單 #" + orderId;
    }

    // 欄位順序與分隔方式不能改，改了會讓舊紀錄全部驗證失敗
    private String computeEvidence() {
        return Sha256.hex(String.join("|", kind.name(), orderType, String.valueOf(orderId), text(signerName),
                signedAt.format(EVIDENCE_TIME), text(documentVersion), text(documentSha256),
                text(operatorUsername), text(operatorName), Sha256.hex(signatureImage)));
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
