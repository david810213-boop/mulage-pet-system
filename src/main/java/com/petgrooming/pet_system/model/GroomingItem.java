package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.enums.CatCoatCategory;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.DogWeightTier;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "grooming_items")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroomingItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String itemCode;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(nullable = false)
    private Double price;

    // 邏輯刪除。要加 @Builder.Default，Lombok 的 builder() 才會套用欄位初始值（否則一律用語言預設值）
    @Builder.Default
    private boolean isDeleted = false;

    // 是否可線上預約。
    // 只有「大美容 / 小美容 / 精緻洗 / 定製洗」設為 true，會出現在 LIFF 預約頁；
    // 其餘調理 / 加購項目為 false，僅供店家現場開單使用。
    //
    // 注意（ddl-auto 陷阱）：這是新增到「既有資料表」的 NOT NULL 欄位。
    // 若只寫 nullable=false 而不給資料庫層級預設值，Hibernate 產生的
    // ALTER TABLE ... ADD COLUMN bookable boolean NOT NULL
    // 會因既有列無值可填而失敗（H2 / MySQL 皆同）。columnDefinition 讓既有列
    // 自動填入 false，新增才能成功。
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean bookable = false;

    // 績效大項分類（決定完成此項目時員工獲得哪個類別的積分）
    @Enumerated(EnumType.STRING)
    @Column(name = "performance_category", nullable = false)
    @Builder.Default
    private PerformanceCategory performanceCategory = PerformanceCategory.OTHER;

    // 積分數（預設從 PerformanceCategory 取，可在後台針對單一項目覆寫）
    @Column(name = "points", nullable = false)
    @Builder.Default
    private Double points = 0.0;

    // 是否可享會員儲值金折扣。洗澡/剪毛/調理類為 true；
    // 剪指甲、局部修剪、除廢毛等單點加購項目為 false，維持原價不打折。
    // 與 performanceCategory（決定積分）完全獨立，不要混用同一套分類判斷。
    //
    // 注意（ddl-auto 陷阱）：新增到既有資料表的 NOT NULL 欄位，需給資料庫層級
    // 預設值，既有列才不會因無值可填導致 ALTER TABLE 失敗（比照 bookable 欄位）。
    // 這裡預設 true（多數項目屬於「洗澡/剪毛」類），啟動時 DataInitializer 會
    // 額外針對已知不打折的項目代碼做一次性修正，不論是全新安裝還是既有資料庫皆會生效。
    @Column(name = "discount_eligible", nullable = false, columnDefinition = "boolean default true")
    @Builder.Default
    private boolean discountEligible = true;

    // 僅限既有客戶——例如「貓咪基礎保養」這種低銷項目，店家規定
    // 不適用初次來店的寵物，這隻寵物完全沒有任何已結帳消費紀錄的話，這個項目
    // 不能被選（預約/開單畫面上直接濾掉，後端送出時也會再擋一次）。
    // 跟 discountEligible 一樣是新增到既有資料表的 NOT NULL 欄位，給資料庫層級預設值。
    @Column(name = "requires_existing_customer", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean requiresExistingCustomer = false;

    // 適用物種——貓咪預約只顯示貓的項目，狗狗預約只顯示狗的項目。
    // null = 兩種都適用（例如清潔費這類共用加購項目），允許 null 不用給資料庫層級預設值。
    @Enumerated(EnumType.STRING)
    @Column(name = "applicable_pet_type")
    private PetType applicablePetType;

    // 菜單簡化——貓咪套餐項目（CAT001~024）依「單層毛/雙層毛/長毛」
    // 進一步細分，LIFF 預約頁依所選毛孩的品種自動判斷結果篩選菜單，顧客只會看到
    // 符合自己貓咪毛髮分類的那 3 項套餐，不用在 24 項裡自己挑。
    // null = 跟毛髮分類無關的項目（貓咪加購 CAT025~028、所有狗狗項目、通用加購），
    // 這種項目不受這個欄位篩選影響，任何毛髮分類的貓都看得到（如果本身是貓咪適用的話）。
    @Enumerated(EnumType.STRING)
    @Column(name = "cat_coat_category")
    private CatCoatCategory catCoatCategory;

    // 狗狗定價流程簡化——DOG001~036 依體重級距標記，
    // LIFF 預約頁/店員開單頁依這隻狗目前的體重（Pet.weight）自動篩選對應級距的
    // 6 個項目（短毛/長毛 × 3 服務等級），不用把 36 項全部攤開。
    // null = 跟體重級距無關的項目（貓咪項目、通用加購），不受這個欄位篩選影響。
    @Enumerated(EnumType.STRING)
    @Column(name = "dog_weight_tier")
    private DogWeightTier dogWeightTier;

    // 狗狗套餐項目再依「毛長」細分：搭配 Pet.coatType（店家後台定義的毛長）自動篩選，
    // 只顯示符合這隻狗實際毛長的那一種，跟體重級距篩選疊加使用（兩個條件都要符合）。
    // 沿用 CoatType（狗狗品項標記 SHORT／MEDIUM／LONG，UNDEFINED 不用在品項上），不另建功能重複的 enum。
    // null = 跟毛長無關的項目（貓咪項目、通用加購），不受這個欄位篩選影響。
    @Enumerated(EnumType.STRING)
    @Column(name = "dog_coat_length")
    private CoatType dogCoatLength;

    // 依體型×毛長篩選的加購（基礎／中階 AD／高階 HC 定制調理），跟精緻洗搭配；
    // 篩選方式跟精緻洗一樣，但不能拿來鎖定固定套餐，鎖定與假日規則也不擋它。見 docs/adr/0011
    @Column(name = "tier_addon", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean tierAddon = false;

    /** 區間價的最高價（price 是最低價），開單後由店員在區間內決定金額；固定價格時是 null。 */
    @Column(name = "price_max")
    private Integer priceMax;

    // ── 品種價目表（見 docs/adr/0018-price-sheet.md）────────────────────────

    /** 這個項目是哪一張品種價目表的一格；不屬於價目表時是 null。 */
    @Column(name = "price_sheet_id")
    private Long priceSheetId;

    /** 價目表裡的服務名稱（例如「洗澡」）。有值代表要依毛孩的品種與體重決定能不能選。 */
    @Column(name = "service_name", length = 40)
    private String serviceName;

    /** 適用體重：大於 minWeightKg、小於等於 maxWeightKg；null 是不限。 */
    @Column(name = "min_weight_kg")
    private Double minWeightKg;

    @Column(name = "max_weight_kg")
    private Double maxWeightKg;

    /** 在價目表裡是第幾欄，編輯頁與選單照這個順序排。 */
    @Column(name = "sheet_column")
    private Integer sheetColumn;

    /** 價目表沒有對應的品種或體重時用的項目，金額由店員現場評估後填寫。 */
    @Column(name = "onsite_quote", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean onsiteQuote = false;

    /** 大美容（洗澡＋剪毛），多寵優惠用來判斷有沒有資格；還沒標記時是 null。 */
    @Column(name = "full_groom")
    private Boolean fullGroom;

    /** 名稱有「大美容」的項目就標記；價目表的項目由服務種類決定，不看名稱。新增與改名時呼叫。 */
    public void markFullGroom() {
        if (!isPetSpecific()) {
            fullGroom = name != null && name.contains("大美容");
        }
    }

    @PrePersist
    void onCreate() {
        if (fullGroom == null) {
            markFullGroom();
        }
    }

    /** 要依毛孩的品種與體重決定能不能選的項目（價目表的格子與現場評估）。 */
    public boolean isPetSpecific() {
        return serviceName != null;
    }

    /** 優惠用來認服務的名稱：價目表的項目名稱帶品種與體重，所以用服務名稱。 */
    public String offerName() {
        return serviceName != null ? serviceName : name;
    }
}
