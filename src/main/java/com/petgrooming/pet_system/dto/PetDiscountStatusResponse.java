package com.petgrooming.pet_system.dto;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

/**
 * LIFF 預約頁顯示「這隻寵物目前的折扣資格狀態」，讓顧客看得到距上次洗澡幾天、優惠期內還是已過期，
 * 以及服務項目價格能不能顯示「原價劃掉＋折扣價」。
 *
 * 服務優惠與會員儲值折扣互斥擇優，這裡分開回傳，前端逐項目取最便宜的一種，
 * 邏輯跟後端 EligibleOffers 一致。
 */
@Getter
@Builder
public class PetDiscountStatusResponse {

    private String petType; // DOG / CAT

    private boolean firstVisitEligible; // 沒有消費紀錄
    private boolean rewashEligible;     // 在回洗優惠期間內

    private Long lastBathDaysAgo;       // 距上次洗澡幾天；店家沒有這個物種的回洗優惠，或查無紀錄時為 null
    private Integer rewashWindowDays;   // 回洗優惠的天數；沒有這種優惠時為 null
    private String rewashLabel;

    private Double memberDiscountRate; // 會員自己的儲值折扣率（1.0 = 沒有折扣）

    private String specialDiscountLabel;    // 優惠名稱，或首次體驗待確認的提示；都不符合為 null
    private Double specialDiscountRate;     // 0.9；都不符合、或首次體驗要到店確認資格時為 null
    private List<String> specialDiscountCategories; // 這個優惠適用的積分分類名稱清單
    private boolean specialDiscountTierAddons;      // 也適用依體型的加購（tierAddon 項目）
    private boolean specialDiscountAllServices;     // 適用全部服務項目，不看分類
    private Integer specialDiscountRoundTo;         // 打折後捨去到這個金額的倍數；不去尾數為 null

    private List<Promotion> otherPromotions; // 同時符合的其他打折優惠
    private String fixedDiscountNotice;      // 整張單折固定金額的優惠說明；沒有時為 null

    /** 一種打折優惠，欄位意義跟 specialDiscount* 相同。 */
    public record Promotion(String label, Double rate, List<String> categories, boolean tierAddons,
                            boolean allServices, Integer roundTo) {
    }
}
