package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.PetType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

/**
 * 品種價目表：適用哪些品種。表裡每一格（服務 × 體重級距）是一筆 GroomingItem，
 * 以 GroomingItem.priceSheetId 對應，見 docs/adr/0018-price-sheet.md。
 */
@Entity
@Table(name = "price_sheet")
@Getter
@Setter
@NoArgsConstructor
public class PriceSheet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "pet_type", nullable = false, length = 10, columnDefinition = "varchar(10) not null")
    private PetType petType;

    @Column(nullable = false, length = 40)
    private String name;

    /** 不分品種都適用，例如依體重收費的加購。 */
    @Column(name = "all_breeds", nullable = false)
    private boolean allBreeds;

    /** 適用的品種與常見的別名，例如「貴賓」「貴賓犬」。 */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "price_sheet_breeds", joinColumns = @JoinColumn(name = "price_sheet_id"))
    @OrderColumn(name = "position")
    @BatchSize(size = 100)
    @Column(name = "breed", nullable = false, length = 40)
    private List<String> breeds = new ArrayList<>();

    /** 捲毛犬種：毛長幾公分以下算短捲毛，超過算長捲毛；不是捲毛犬種時是 null。 */
    @Column(name = "curly_split_cm")
    private Integer curlySplitCm;

    /** 新增毛孩的品種選單把同一個分類的價目表放在一起，例如「長毛犬種」；沒填就用價目表名稱當分類。 */
    @Column(length = 20)
    private String category;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    private LocalDateTime updatedAt;

    private String updatedBy;
}
