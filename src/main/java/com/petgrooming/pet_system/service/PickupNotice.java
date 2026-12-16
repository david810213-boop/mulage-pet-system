package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.StoreInfo;
import com.petgrooming.pet_system.enums.MessageVariable;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.model.User;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 「美容完成，請來接寶貝」的 LINE 通知，預約與現場單共用。
 * 一般請家長在店家設定的時數內接回；但那時候已經超過最後接回時間時，
 * 改成請家長在最後接回時間前接回，已經過了就請家長盡快接回。
 */
@Component
@RequiredArgsConstructor
public class PickupNotice {

    private final LineNotifier lineNotifier;
    private final StoreProfileService storeProfileService;

    public void send(User customer, String petName) {
        StoreInfo store = storeProfileService.current();
        lineNotifier.toCustomer(NotificationType.SERVICE_COMPLETED, customer,
                values(petName, LocalTime.now(), store.getLastPickupTime(), store.getPickupHours()));
    }

    static Map<MessageVariable, String> values(String petName, LocalTime finishedAt, LocalTime lastPickup,
                                               int pickupHours) {
        Map<MessageVariable, String> values = new EnumMap<>(MessageVariable.class);
        values.put(MessageVariable.PET_NAME, petName);
        values.put(MessageVariable.PICKUP_DEADLINE, deadlinePhrase(finishedAt, lastPickup, pickupHours));
        return values;
    }

    static String deadlinePhrase(LocalTime finishedAt, LocalTime last, int pickupHours) {
        if (!finishedAt.isBefore(last)) {
            return "收到通知後盡快";
        }
        // 用分鐘比較，避免加上時數跨過午夜後時間反而變小
        int finishedMinutes = finishedAt.getHour() * 60 + finishedAt.getMinute();
        int lastMinutes = last.getHour() * 60 + last.getMinute();
        if (finishedMinutes + pickupHours * 60 <= lastMinutes) {
            return withinHours(pickupHours);
        }
        return "今天 " + last + " 前";
    }

    static String withinHours(int hours) {
        return hours + " 小時內";
    }
}
