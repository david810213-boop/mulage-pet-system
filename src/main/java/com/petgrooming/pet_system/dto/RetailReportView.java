package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.enums.RetailSaleSource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 零售報表畫面用的資料：期間合計、依商品、依美容師、明細。 */
public record RetailReportView(
        LocalDate from,
        LocalDate to,
        Long productId,
        Long sellerId,
        int poolRatePercent,
        Totals totals,
        List<ProductRow> products,
        List<SellerRow> sellers,
        List<Line> lines) {

    /** 合計。毛利率是百分比（小數一位），營業額 0 時為 null。 */
    public record Totals(int quantity, int revenue, int cost, int profit, Double marginPercent,
                         int personalBonus, int poolBonus, int remainingProfit, int returnedQuantity) {
    }

    public record ProductRow(Long productId, String productName, Totals totals) {
    }

    /** sellerId 為 null＝還沒指定銷售美容師，-1＝無人推薦。poolBonus 是這些銷售進團體獎金池的金額（回購依比例提撥，無人推薦的首次銷售是毛利 20%）。 */
    public record SellerRow(Long sellerId, String sellerName, Totals totals) {
    }

    /**
     * 一張單的一個商品。firstPurchase：會員第一次買這個商品；guest：散客（沒有會員）一律算回購；
     * bonusTracked：功能上線後結帳的單才算獎金。
     */
    public record Line(RetailSaleSource source, Long orderId, String orderCode, LocalDateTime paidAt,
                       String memberName, Long productId, String productName,
                       int quantity, int revenue, int cost, int profit,
                       boolean firstPurchase, boolean guest, boolean bonusTracked,
                       Long sellerId, String sellerName, int personalBonus, int poolBonus,
                       int returnedQuantity, int unitPrice) {

        public String purchaseLabel() {
            if (guest) {
                return "散客（回購）";
            }
            return firstPurchase ? "首次" : "回購";
        }
    }
}
