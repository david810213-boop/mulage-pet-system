package com.petgrooming.pet_system.dto;

/**
 * 店員取消畫面的臨時取消扣款。
 *
 * @param balance   儲值金餘額，也是最多可以扣的金額
 * @param suggested 帶入的建議金額；0 代表不帶入
 * @param hint      規則說明
 */
public record LateCancelView(int balance, int suggested, String hint) {
}
