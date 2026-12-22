package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.model.WalkInOrderItem;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 現場單回傳格式
 */
@Data
public class WalkInOrderResponse {
    private Long id;
    private String memberUsername;
    private String memberName;
    private String petName;
    private int totalAmount;
    private Integer chargedAmount; // 實際扣款金額（打折後），null 代表跟 totalAmount 相同或尚未結帳
    private Integer tailRounding; // 尾數折讓，已從 chargedAmount 扣掉；沒有時為 null
    private String createdBy;
    private String note;
    private LocalDateTime createdAt;
    private boolean paid;
    private String paymentMethodLabel;
    private LocalDateTime paymentTime;
    private boolean pendingWireTransfer; // 已選匯款但店家尚未確認收款（比照預約的待對帳機制）
    private boolean serviceEndedDone;
    private boolean finalCheckDone;
    // 這張單是否含有美容服務項目——true 才需要走「結束服務→核對」流程，
    // 純零售商品訂單（false）可以直接結帳。
    private boolean requiresServiceFlow;
    private List<ItemLine> items;

    @Data
    public static class ItemLine {
        private Long itemId;
        private Long groomingItemId;
        private String itemName;
        private int price;
        private double points;
        private Long operatorStaffId;
        private String operator;        // 經手人姓名（顯示用）
        private boolean operatorFilled;
        private boolean discountEligible; // 是否可享會員儲值金折扣
        // 回洗優惠與會員折扣只能擇一，消費明細要能看出「實際套用的是哪一種」
        private boolean rewashEligible; // 這個項目是否符合回洗優惠資格（僅限有綁定會員、且該會員的貓距上次洗澡未滿90天）
        private boolean firstVisitEligible; // 這個項目是否符合狗狗首次體驗優惠資格
        private PromotionLabel promotion; // 符合的服務優惠（擇優後）；都不符合時是 null
        private DiscountType appliedDiscountType; // 已結帳才有值；未結帳為 null
        private String appliedDiscountLabel; // 已結帳時實際套用的折扣名稱
        private Long retailProductId; // 非 null 代表這一列是零售商品加購
        private boolean retailItem;   // 方便前端判斷是不是零售商品（不用另外判斷 groomingItemId == null 這種間接方式）
        // 這個項目本身的體重級距（SMALL~EXTRA_LARGE/null）。結帳頁的「鎖定為固定套餐」按鈕用這個欄位判斷，
        // 不要拿「新增服務項目」選單那份依目前體重篩過的清單反查——狗的體重若還沒更新，會找不到可鎖定的項目。
        private String dogWeightTier;
        // 開單後還能調整金額的範圍（見 PriceBounds）；固定價格時兩個都是 null
        private Integer priceMin;
        private Integer priceMax;

        static ItemLine from(WalkInOrderItem oi) {
            ItemLine l = new ItemLine();
            l.setItemId(oi.getId());
            l.setGroomingItemId(oi.getGroomingItemId());
            l.setItemName(oi.isReturned() ? oi.getItemName() + "（已退貨）" : oi.getItemName());
            l.setPrice(oi.getPrice());
            l.setPriceMin(oi.getPriceMin());
            l.setPriceMax(oi.getPriceMax());
            l.setPoints(oi.getPoints());
            if (oi.getOperatorStaff() != null) {
                l.setOperatorStaffId(oi.getOperatorStaff().getId());
                l.setOperator(oi.getOperatorStaff().getName()
                        + (oi.getOperatorStaff2() != null ? "、" + oi.getOperatorStaff2().getName() : "")); // 雙人經手
            }
            l.setOperatorFilled(oi.isOperatorFilled());
            l.setDiscountEligible(oi.isDiscountEligible());
            l.setRetailProductId(oi.getRetailProductId());
            l.setRetailItem(oi.getRetailProductId() != null);
            return l;
        }
    }

    public static WalkInOrderResponse from(WalkInOrder o) {
        WalkInOrderResponse res = new WalkInOrderResponse();
        res.setId(o.getId());
        if (o.getMember() != null) {
            res.setMemberUsername(o.getMember().getUsername());
            res.setMemberName(o.getMember().getName());
        }
        res.setPetName(o.getPetName());
        res.setTotalAmount(o.getTotalAmount());
        res.setChargedAmount(o.getChargedAmount());
        res.setTailRounding(o.getTailRounding());
        res.setCreatedBy(o.getCreatedBy());
        res.setNote(o.getNote());
        res.setCreatedAt(o.getCreatedAt());
        res.setPaid(o.isPaid());
        res.setPaymentMethodLabel(o.paymentLabel() != null ? o.paymentLabel() : null);
        res.setPaymentTime(o.getPaymentTime());
        res.setPendingWireTransfer(
                o.getPaymentMethod() == PaymentMethod.WIRE_TRANSFER
                        && !o.isPaid());
        res.setServiceEndedDone(o.isServiceEndedDone());
        res.setFinalCheckDone(o.isFinalCheckDone());
        res.setRequiresServiceFlow(o.getItems().stream().anyMatch(i -> i.getGroomingItemId() != null));
        res.setItems(o.getItems().stream().map(ItemLine::from).toList());
        return res;
    }
}
