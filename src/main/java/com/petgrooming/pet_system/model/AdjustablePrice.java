package com.petgrooming.pet_system.model;

/** 開單後可能還要調整金額的項目列（預約與現場單共用），範圍見 {@link PriceBounds}。 */
public interface AdjustablePrice {

    String getItemName();

    int getPrice();

    Integer getPriceMin();

    Integer getPriceMax();
}
