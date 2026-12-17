package com.petgrooming.pet_system.dto;

import java.time.LocalDate;

/**
 * 核對頁要不要問「第一次來店嗎？」。
 *
 * @param firstVisitOffer 選第一次來店時結帳套用的優惠，例如「首次體驗 9 折」
 * @param rewashOffer     回洗優惠的說明，有值時多問上次洗澡日期；這個物種沒有回洗優惠時是 null
 * @param today           日期欄位的上限
 */
public record FirstVisitQuestion(String petName, String firstVisitOffer, String rewashOffer, LocalDate today) {
}
