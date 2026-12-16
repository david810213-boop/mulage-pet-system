package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.config.BusinessHours;

import java.time.LocalTime;

/**
 * 「美容完成，請來接寶貝」的 LINE 通知文字，預約與現場單共用同一份模板。
 * 一般請家長 2 小時內接回；但 2 小時後已經超過最後接寵物時間（19:30）時，
 * 改成請家長在 19:30 前接回，已經過了 19:30 就請家長盡快接回。
 * 裝飾符號用 Java Unicode 逃逸序列寫，避免存檔時位元組被弄壞（見 CLAUDE.md 第四節）。
 */
public final class PickupNotice {

    static final int PICKUP_HOURS = 2;

    private PickupNotice() {
    }

    public static String text(String petName, LocalTime finishedAt) {
        return String.format(
                "【慕沐村 Mulage pet】%n"
                        + "\ud80c\udc83 \u2726 美容完成 \u2726 \ud80c\udc83%n"
                        + "%s的美容服務完成囉 \u025e%n"
                        + "再麻煩家長於 %s%n"
                        + "前來接寶貝回家 \u2661",
                petName, deadlinePhrase(finishedAt));
    }

    static String deadlinePhrase(LocalTime finishedAt) {
        LocalTime last = BusinessHours.LAST_PICKUP;
        if (!finishedAt.isBefore(last)) {
            return "收到通知後盡快";
        }
        // 用分鐘比較，避免加 2 小時跨過午夜後時間反而變小
        int finishedMinutes = finishedAt.getHour() * 60 + finishedAt.getMinute();
        int lastMinutes = last.getHour() * 60 + last.getMinute();
        if (finishedMinutes + PICKUP_HOURS * 60 <= lastMinutes) {
            return PICKUP_HOURS + " 小時內";
        }
        return "今天 " + last + " 前";
    }
}
