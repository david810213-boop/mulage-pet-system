package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.DiscountType;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * LIFF「我的預約」頁面點擊某筆預約後顯示的完整消費明細。
 * 服務項目優先顯示現場開單（AppointmentItem）的實際明細（有經手人資訊），
 * 若這筆預約沒有走過現場開單流程（例如舊資料），才退回顯示預約時勾選的項目。
 */
@Data
@Builder
public class AppointmentDetailResponse {
    private String appointmentCode;
    private String petName;
    private String petType;
    private LocalDate date;
    private LocalTime startTime;
    private LocalTime endTime;
    private String statusLabel;
    private boolean cancelled;
    private String memberNote;
    private List<DetailItem> items;
    private int totalAmount;      // 帳面總額（未打折）
    private boolean quotePending; // 初次・現場評估、還沒開單＝金額現場報價
    private Integer chargedAmount; // 實際扣款金額（有打折的話會比 totalAmount 少；null 代表跟 totalAmount 相同或尚未結帳）
    private Integer tailRounding; // 尾數折讓，已從 chargedAmount 扣掉；沒有時為 null
    private boolean paid;
    private String paymentMethodLabel;
    private LocalDateTime paymentTime;
    private String handledBy; // 只回給員工；顧客（LIFF）查看時為 null
    // 核對時留下的美容狀況備註與照片，顧客在 LIFF 明細看得到
    private String groomingNote;
    private List<String> groomingPhotos;

    @Data
    @Builder
    public static class DetailItem {
        private Long itemId; // 現場加購的零售商品需要能個別移除，其餘（selectedItems 舊資料）為 null
        private String name;
        private int price;
        private String operatorName; // 現場開單項目的經手人，只回給員工；顧客查看或一般預約項目為 null
        private boolean discountEligible; // 這個項目是否可享會員折扣（僅代表項目本身的靜態設定，不代表本次是否真的有打折）
        // 90天回洗優惠與會員折扣只能擇一，消費明細要能看出「實際套用的是哪一種」
        private boolean rewashEligible; // 這個項目是否符合回洗優惠資格（貓咪洗澡 + 距上次洗澡未滿90天）
        private boolean firstVisitEligible; // 這個項目是否符合狗狗首次體驗優惠資格
        private PromotionLabel promotion; // 符合的服務優惠（擇優後）；都不符合時是 null
        private boolean retailItem; // 是否為結帳頁加購的零售商品（不打折、不算回洗優惠）
        private DiscountType appliedDiscountType; // 已結帳的預約：實際套用的折扣種類；未結帳（尚未選付款方式）則為 null
        private String appliedDiscountLabel; // 已結帳時實際套用的折扣名稱
        // 狗狗定價流程簡化——這個項目對應的真正 GroomingItem
        // id（不是 itemId 那個 AppointmentItem 自己的流水號），以及它自帶的體重級距標記，
        // 供結帳頁「鎖定為固定套餐」按鈕判斷用，不用再另外反查一份會隨體重浮動的清單
        // （這個做法是修正過現場開單那邊同類型 bug 之後，這裡直接照正確方式一次做對）。
        private Long groomingItemId;
        private String dogWeightTier;
        // 開單後還能調整金額的範圍（見 PriceBounds）；固定價格時兩個都是 null
        private Integer priceMin;
        private Integer priceMax;
    }
}