package com.petgrooming.pet_system.dto;

/**
 * 核對頁的會員等級與金額統計（預約、現場單，網頁版與手機版共用）。
 *
 * @param memberTier     會員等級說明，例如「金卡（儲值金付款享 9 折，到期 2027-03-01）」
 * @param total          總金額：本次項目原價合計
 * @param discounted     折扣後金額：跟結帳頁相同的擇優規則算出的金額
 * @param discountedNote 折扣後金額的補充說明（用哪種付款方式、其他付款方式的金額），沒有時為 null
 * @param depositCredit  已付、結帳時會再折抵的訂金
 */
public record CheckSummaryView(String memberTier, int total, int discounted, String discountedNote,
                               int depositCredit) {
}
