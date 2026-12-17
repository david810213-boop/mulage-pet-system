package com.petgrooming.pet_system.model;

import com.petgrooming.pet_system.exception.BusinessException;
import java.util.Collection;

/**
 * 一筆開單項目的金額可以調整到多少。
 * 固定價格：兩個都是 null；區間價：最低到最高；現場評估：從 0 起、沒有上限，0 代表還沒評估。
 */
public record PriceBounds(Integer min, Integer max) {

    private static final PriceBounds FIXED = new PriceBounds(null, null);
    private static final PriceBounds ONSITE = new PriceBounds(0, null);
    /** 防止多打一個 0；單項美容不會超過這個金額。 */
    private static final int LIMIT = 100_000;

    public static PriceBounds of(GroomingItem item) {
        if (item.isOnsiteQuote()) {
            return ONSITE;
        }
        return item.getPriceMax() == null ? FIXED
                : new PriceBounds((int) Math.round(item.getPrice()), item.getPriceMax());
    }

    public static PriceBounds of(AdjustablePrice line) {
        return new PriceBounds(line.getPriceMin(), line.getPriceMax());
    }

    /** 核對與結帳前呼叫：現場評估的項目一定要先填金額，否則會用 0 元結掉。 */
    public static void requireQuoted(Collection<? extends AdjustablePrice> lines) {
        for (AdjustablePrice line : lines) {
            if (of(line).pending(line.getPrice())) {
                throw new BusinessException("「" + line.getItemName() + "」還沒填評估金額，請先按「改價」填寫");
            }
        }
    }

    public boolean adjustable() {
        return min != null;
    }

    /** 現場評估的項目還沒填金額。 */
    public boolean pending(int price) {
        return adjustable() && max == null && price == 0;
    }

    public void check(int price) {
        if (!adjustable()) {
            throw new BusinessException("這個項目是固定價格，不能調整金額");
        }
        if (max == null ? price <= 0 || price > LIMIT : price < min || price > max) {
            throw new BusinessException(max == null ? "金額要大於 0，且不超過 " + LIMIT
                    : "這個項目的金額要在 $" + min + " 到 $" + max + " 之間");
        }
    }
}
