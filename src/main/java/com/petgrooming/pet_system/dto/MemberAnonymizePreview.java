package com.petgrooming.pet_system.dto;

import java.util.List;

/** 會員匿名化確認頁：blockers 有內容時不能執行。 */
public record MemberAnonymizePreview(String username, String name, int petCount, int appointmentCount,
                                     int walkInOrderCount, int signatureCount, List<String> blockers) {
    public MemberAnonymizePreview {
        blockers = List.copyOf(blockers);
    }
}
