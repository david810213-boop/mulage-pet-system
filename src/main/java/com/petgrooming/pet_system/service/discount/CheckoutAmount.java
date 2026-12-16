package com.petgrooming.pet_system.service.discount;

import java.util.List;

/**
 * 整張單折扣後的金額。
 *
 * @param amount       應收金額，尾數折讓已扣除
 * @param tailRounding 尾數折讓合計；null 表示這張單不適用去尾數（沒有貓咪服務促銷，或開關關閉）
 */
public record CheckoutAmount(int amount, Integer tailRounding) {

    static CheckoutAmount of(List<DiscountResolution> lines, boolean tailRoundingApplied) {
        double total = lines.stream().mapToDouble(DiscountResolution::price).sum();
        double tail = lines.stream().mapToDouble(DiscountResolution::tailRounding).sum();
        return new CheckoutAmount((int) Math.round(total), tailRoundingApplied ? (int) Math.round(tail) : null);
    }

    /** 沒有任何折扣，照帳面金額收。 */
    public static CheckoutAmount undiscounted(int amount) {
        return new CheckoutAmount(amount, null);
    }

    /** 給畫面用：沒有尾數折讓時為 0。 */
    public int tailRoundingOrZero() {
        return tailRounding == null ? 0 : tailRounding;
    }
}
