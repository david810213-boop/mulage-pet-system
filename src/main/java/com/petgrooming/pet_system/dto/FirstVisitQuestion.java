package com.petgrooming.pet_system.dto;

import java.time.LocalDate;

/**
 * 核對頁要不要問「第一次來店嗎？」。
 *
 * @param firstVisitOffer 選第一次來店時結帳套用的優惠，例如「首次體驗 9 折」；優惠暫停時是空字串
 * @param rewashOffer     回洗優惠的說明，有值時多問上次洗澡日期；這個物種沒有回洗優惠時是 null
 * @param today           日期欄位的上限
 * @param answer          先保存核對單時選好的答案（FirstVisitAnswer 的名稱），打開核對頁時帶回，沒有時為 null
 * @param lastBathDate    先保存核對單時填的上次洗澡日期
 */
public record FirstVisitQuestion(String petName, String firstVisitOffer, String rewashOffer, LocalDate today,
                                 String answer, LocalDate lastBathDate) {

    public FirstVisitQuestion(String petName, String firstVisitOffer, String rewashOffer, LocalDate today) {
        this(petName, firstVisitOffer, rewashOffer, today, null, null);
    }

    /** 送出核對失敗回到核對頁時，帶回剛剛選的答案。 */
    public FirstVisitQuestion withAnswer(FirstVisitReply reply) {
        if (reply == null || reply.firstVisitAnswer() == null) {
            return this;
        }
        return new FirstVisitQuestion(petName, firstVisitOffer, rewashOffer, today, reply.firstVisitAnswer().name(), reply.lastBathDate());
    }

    /** 帶回已保存核對單裡的答案。 */
    public FirstVisitQuestion withSaved(FinalCheckDraftView draft) {
        if (draft == null || draft.firstVisitAnswer() == null) {
            return this;
        }
        return new FirstVisitQuestion(petName, firstVisitOffer, rewashOffer, today, draft.firstVisitAnswer(), draft.lastBathDate());
    }
}
