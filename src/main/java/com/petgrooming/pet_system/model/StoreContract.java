package com.petgrooming.pet_system.model;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * 一個版本的定型化契約：店家自己的內容，加上條文範本的版本。
 * 只能新增、不能修改，顧客簽過的版本才能隨時還原全文；最後一筆是目前使用的版本。見 docs/adr/0023-store-contract.md。
 */
@Entity
@Immutable
@Table(name = "store_contracts")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StoreContract {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 契約版本，記在每筆預約與簽名紀錄上。 */
    @Column(nullable = false, unique = true, length = 20)
    private String version;

    /** 條文範本，對應 resources/contract 的檔名。 */
    @Column(name = "template_version", nullable = false, length = 20)
    private String templateVersion;

    @Column(name = "short_name", nullable = false, length = 20)
    private String shortName;

    @Column(name = "legal_name", nullable = false, length = 60)
    private String legalName;

    @Column(name = "tax_id", length = 8)
    private String taxId;

    @Column(name = "owner_name", nullable = false, length = 30)
    private String ownerName;

    @Column(nullable = false, length = 30)
    private String phone;

    @Column(length = 100)
    private String email;

    @Column(length = 60)
    private String instagram;

    @Column(name = "line_id", length = 60)
    private String lineId;

    @Column(name = "business_hours", nullable = false, length = 40)
    private String businessHours;

    @Column(name = "closed_days", length = 60)
    private String closedDays;

    @Column(nullable = false, length = 120)
    private String address;

    /** 公開契約頁的網址。 */
    @Column(name = "public_url", nullable = false, length = 200)
    private String publicUrl;

    /** 第一審管轄法院。 */
    @Column(nullable = false, length = 30)
    private String court;

    /** 通知完成後幾小時內要接回。 */
    @Column(name = "pickup_hours", nullable = false)
    private int pickupHours;

    @Column(name = "late_fee_per_hour", nullable = false)
    private int lateFeePerHour;

    /** 服務前解約的行政手續費；0 是不收。 */
    @Column(name = "cancel_fee", nullable = false)
    private int cancelFee;

    /** 條文註明手續費不超過契約總費用的 5%。 */
    @Column(name = "cancel_fee_capped", nullable = false)
    private boolean cancelFeeCapped;

    @Builder.Default
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "store_contract_clinics", joinColumns = @JoinColumn(name = "store_contract_id"))
    @OrderColumn(name = "position")
    private List<ContractClinic> clinics = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;
}
