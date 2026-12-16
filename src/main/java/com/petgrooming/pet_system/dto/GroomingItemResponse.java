package com.petgrooming.pet_system.dto;



import com.petgrooming.pet_system.model.GroomingItem;

import lombok.Data;

@Data
public class GroomingItemResponse {
    private Long id;
    private String itemCode;
    private String name;
    private String description;
    private Double price;
    private boolean bookable;   // 是否可線上預約
    private String performanceCategory; // 積分分類名稱（例如 OTHER / SPECIAL），供前端判斷是否為特殊/不計分項目
    private Double points; // 這個項目實際的積分（已考慮個別覆寫，不是分類預設值）
    private boolean requiresExistingCustomer; // 僅限既有客戶
    private String applicablePetType; // 適用物種（DOG/CAT/null=兩者皆可）
    private String catCoatCategory; // 貓咪毛髮分類（SINGLE_LAYER/DOUBLE_LAYER/LONG_HAIR/null=與毛髮分類無關）
    private String dogWeightTier;
    // 狗狗毛長篩選用
    private String dogCoatLength; // 狗狗體重級距（SMALL~EXTRA_LARGE/null=與體重級距無關）
    // 假日限定套餐——這個項目是不是「完整套餐」
    // （有副組成的項目才算），由 GroomingServiceImpl 組裝時額外查好塞進來，
    // 不是從 GroomingItem entity 直接映射（entity 本身沒有這個概念，是從
    // 「有沒有副組成」這個既有訊號動態算出來的）。
    private Boolean isPackage;
    // LIFF 預約頁要顯示「原價劃掉+折扣價」，需要知道這個項目是否參與會員儲值折扣。
    private boolean discountEligible;
    // 依體型×毛長篩選的加購（見 GroomingItem.tierAddon）
    private boolean tierAddon;
    // 品種價目表的項目：能不能選看毛孩的 menuItemIds，不套用其他體型規則
    private boolean petSpecific;
    private String serviceName;
    // 區間價的最高價；固定價格時是 null
    private Integer priceMax;
    private boolean onsiteQuote; // 現場評估後才報價
    private String priceLabel;   // 給畫面顯示的價格，例如「$800」「$800–900」「現場評估」

    // 靜態工廠：將 Entity 映射成 DTO
    public static GroomingItemResponse from(GroomingItem item) {
        GroomingItemResponse res = new GroomingItemResponse();
        res.setId(item.getId());
        res.setItemCode(item.getItemCode());
        res.setName(item.getName());
        res.setDescription(item.getDescription());
        res.setPrice(item.getPrice());
        res.setBookable(item.isBookable());
        res.setPerformanceCategory(item.getPerformanceCategory() != null ? item.getPerformanceCategory().name() : null);
        res.setPoints(item.getPoints());
        res.setRequiresExistingCustomer(item.isRequiresExistingCustomer());
        res.setApplicablePetType(item.getApplicablePetType() != null ? item.getApplicablePetType().name() : null);
        res.setCatCoatCategory(item.getCatCoatCategory() != null ? item.getCatCoatCategory().name() : null);
        res.setDogWeightTier(item.getDogWeightTier() != null ? item.getDogWeightTier().name() : null);
        res.setDogCoatLength(item.getDogCoatLength() != null ? item.getDogCoatLength().name() : null);
        res.setDiscountEligible(item.isDiscountEligible());
        res.setTierAddon(item.isTierAddon());
        res.setPetSpecific(item.isPetSpecific());
        res.setServiceName(item.getServiceName());
        res.setPriceMax(item.getPriceMax());
        res.setOnsiteQuote(item.isOnsiteQuote());
        res.setPriceLabel(priceLabel(item.getPrice(), item.getPriceMax(), item.isOnsiteQuote()));
        return res;
    }

    public static String priceLabel(double price, Integer priceMax, boolean onsiteQuote) {
        if (onsiteQuote) {
            return "現場評估";
        }
        long rounded = Math.round(price);
        return priceMax == null ? "$" + rounded : "$" + rounded + "–" + priceMax;
    }
}