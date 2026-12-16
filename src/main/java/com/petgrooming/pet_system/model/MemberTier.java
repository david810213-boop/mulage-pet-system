package com.petgrooming.pet_system.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 會員卡等級：單筆儲值到門檻就取得。錢包只存 code，見 docs/adr/0019-member-tier.md。 */
@Entity
@Table(name = "member_tier_config")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemberTier {

    public static final int FULL_PRICE = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 錢包記錄的等級代碼，建立後不能改。 */
    @Column(nullable = false, unique = true, updatable = false, length = 20)
    private String code;

    @Column(nullable = false, length = 20)
    private String name;

    /** 單筆儲值多少取得；等級高低也用這個比較。 */
    @Column(name = "min_amount", nullable = false)
    private int minAmount;

    /** 服務折扣：付原價的百分之幾，95 是 95 折，100 是沒有折扣。 */
    @Column(name = "discount_percent", nullable = false)
    @Builder.Default
    private int discountPercent = FULL_PRICE;

    /** 每次儲值加贈的金額，0 是不送。 */
    @Column(nullable = false)
    private int bonus;

    /** 有效幾個月；null 是沒有期限。 */
    @Column(name = "valid_months")
    private Integer validMonths;

    /** 買商品時是否適用商品各自設定的會員價。 */
    @Column(name = "member_price", nullable = false)
    private boolean memberPrice;

    /** 買商品一律打的折扣，算法同 discountPercent；null 是沒有。 */
    @Column(name = "retail_percent")
    private Integer retailPercent;

    /** 停用後不會再有人取得，已經持有的會員維持原本的優惠到期滿。 */
    @Column(nullable = false)
    @Builder.Default
    private boolean available = true;

    public double getDiscount() {
        return discountPercent / 100.0;
    }

    public boolean hasDiscount() {
        return discountPercent < FULL_PRICE;
    }
}
