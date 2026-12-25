package com.petgrooming.pet_system.dto;

import java.time.LocalDate;

/**
 * 核對頁要不要問「第一次來店嗎？」；cat 為 true 時多問上次洗澡日期，today 是日期欄位的上限。
 * discountOffered：這種毛孩目前有沒有首次體驗優惠；沒有時仍要問，初體驗統計與大型犬訂金都靠這個答案。
 * answer、lastBathDate 是先保存核對單時選好的答案（FirstVisitAnswer 的名稱），打開核對頁時帶回，沒有時為 null。
 */
public record FirstVisitQuestion(String petName, boolean cat, LocalDate today, boolean discountOffered,
                                 String answer, LocalDate lastBathDate) {

    public FirstVisitQuestion(String petName, boolean cat, LocalDate today, boolean discountOffered) {
        this(petName, cat, today, discountOffered, null, null);
    }

    /** 送出核對失敗回到核對頁時，帶回剛剛選的答案。 */
    public FirstVisitQuestion withAnswer(FirstVisitReply reply) {
        if (reply == null || reply.firstVisitAnswer() == null) {
            return this;
        }
        return new FirstVisitQuestion(petName, cat, today, discountOffered, reply.firstVisitAnswer().name(),
                reply.lastBathDate());
    }

    /** 帶回已保存核對單裡的答案。 */
    public FirstVisitQuestion withSaved(FinalCheckDraftView draft) {
        if (draft == null || draft.firstVisitAnswer() == null) {
            return this;
        }
        return new FirstVisitQuestion(petName, cat, today, discountOffered, draft.firstVisitAnswer(), draft.lastBathDate());
    }
}
