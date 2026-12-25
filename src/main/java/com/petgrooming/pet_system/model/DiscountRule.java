package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.DiscountScope;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 一項服務優惠：誰有資格（type、petType 與對應的條件）、哪些項目適用（scope）、優惠多少（percent 或 amountOff 擇一）。
 * 跟其他優惠、會員儲值折扣都只取最便宜的一種，不疊加，見 docs/adr/0021-discount-rule.md。
 */
@Entity
@Table(name = "discount_rule")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DiscountRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, columnDefinition = "varchar(20) not null")
    private DiscountType type;

    /** 結帳與明細顯示的名稱。 */
    @Column(nullable = false, length = 20)
    private String name;

    /** 顧客在 LINE 看到的名稱；null 是跟 name 相同。 */
    @Column(name = "public_name", length = 20)
    private String publicName;

    /** 限定的物種；null 是狗貓都可以。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "pet_type", length = 10, columnDefinition = "varchar(10)")
    private PetType petType;

    /** 付原價的百分之幾（90 是 9 折）；折固定金額時是 null。 */
    @Column
    private Integer percent;

    /** 整張單折多少元，只折一次；打折時是 null。 */
    @Column(name = "amount_off")
    private Integer amountOff;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, columnDefinition = "varchar(20) not null")
    private DiscountScope scope;

    /** 回洗：距離上次洗澡未滿幾天。 */
    @Column(name = "window_days")
    private Integer windowDays;

    /** 多寵：同一天至少幾隻。 */
    @Column(name = "min_pets")
    private Integer minPets;

    /** 多寵：只計算有做大美容（洗澡＋剪毛）的毛孩。 */
    @Column(name = "full_groom_only", nullable = false)
    private boolean fullGroomOnly;

    /**
     * 要跟洗澡一起消費才有優惠的服務，換行分隔，做到其中一項就算；null 是沒有這個條件。
     * 存的是服務名稱（價目表的服務名稱，或服務項目的名稱），所以各體重級距不用分開設定。
     */
    @Column(name = "combo_services", length = 1000)
    private String comboServices;

    /** 打折後每項服務捨去到 50 元的倍數，見 docs/adr/0015-tail-rounding.md。 */
    @Column(name = "round_tail", nullable = false)
    private boolean roundTail;

    /** 服務日期從哪一天開始適用；null 是不限。 */
    @Column(name = "start_date")
    private LocalDate startDate;

    /** 服務日期到哪一天為止（含當天）；null 是不限。 */
    @Column(name = "end_date")
    private LocalDate endDate;

    public boolean isActiveOn(LocalDate date) {
        return (startDate == null || !date.isBefore(startDate)) && (endDate == null || !date.isAfter(endDate));
    }

    public boolean matches(PetType type) {
        return petType == null || petType == type;
    }

    public List<String> comboServiceNames() {
        return comboServices == null ? List.of() : comboServices.lines().toList();
    }

    /** 這張單的服務有沒有達到「一起消費」的條件：要有適用的主要服務（洗澡），再加上指定服務其中一項。 */
    public boolean comboMetBy(List<GroomingItem> services) {
        List<String> combo = comboServiceNames();
        if (combo.isEmpty()) {
            return true;
        }
        DiscountScope main = scope == DiscountScope.ALL ? DiscountScope.MAIN : scope;
        return services.stream().anyMatch(item -> combo.contains(item.offerName()))
                && services.stream().anyMatch(item -> !combo.contains(item.offerName()) && !item.isTierAddon()
                        && main.covers(petType, item.getPerformanceCategory(), false));
    }

    /** 「洗澡與 SPA 一起消費」；沒有這個條件時是空字串。 */
    public String comboText() {
        List<String> combo = comboServiceNames();
        return combo.isEmpty() ? "" : (scope == DiscountScope.BATH || scope == DiscountScope.BATH_AND_CARE
                ? "洗澡" : "洗澡（或洗澡＋剪毛）") + "與 " + String.join("／", combo) + " 一起消費";
    }

    /** 這個項目適不適用；呼叫端要先排除零售商品與自訂金額的項目。 */
    public boolean appliesTo(PerformanceCategory category, boolean tierAddon) {
        return scope.covers(petType, category, tierAddon);
    }

    public boolean isFixedAmount() {
        return amountOff != null;
    }

    /** 折扣率，例如 0.9 代表 9 折；折固定金額時是 1。 */
    public double rate() {
        return percent == null ? 1.0 : percent / 100.0;
    }

    /** 「9 折」「95 折」「折 $50」。 */
    public String offerText() {
        if (isFixedAmount()) {
            return "折 $" + amountOff;
        }
        return (percent % 10 == 0 ? percent / 10 : percent) + " 折";
    }

    public String displayNameForCustomer() {
        return publicName == null ? name : publicName;
    }
}
