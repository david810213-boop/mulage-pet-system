package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.model.Pet;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 美容照片能不能在社群分享。毛孩資料上的回答只是先問，正式同意以簽契約時的勾選為準（契約第二十一條）；
 * 改成不同意則立即生效，見 docs/adr/0025-photo-share-consent.md。
 */
@Service
@RequiredArgsConstructor
public class PhotoShareConsentService {

    private final LineNotifier lineNotifier;

    /** 飼主在毛孩資料的回答；沒有回答（null）或沒有改變時不動。呼叫端負責儲存。 */
    public void answer(Pet pet, Boolean consent) {
        if (consent == null || consent.equals(pet.getPhotoShareConsent())) {
            return;
        }
        pet.setPhotoShareConsent(consent);
        pet.setPhotoShareAnsweredAt(LocalDateTime.now());
        if (!consent) {
            withdraw(pet);
        }
    }

    /** 簽契約時的勾選，會蓋掉毛孩資料上的回答。呼叫端負責儲存。 */
    public void sign(Pet pet, boolean consent) {
        LocalDateTime now = LocalDateTime.now();
        pet.setPhotoShareConsent(consent);
        pet.setPhotoShareAnsweredAt(now);
        if (consent) {
            pet.setPhotoShareSignedAt(now);
        } else {
            withdraw(pet);
        }
    }

    /** 原本簽過同意的才通知：只有這些毛孩的照片可能已經分享出去，需要刪除。 */
    private void withdraw(Pet pet) {
        if (pet.getPhotoShareSignedAt() == null) {
            return;
        }
        pet.setPhotoShareSignedAt(null);
        lineNotifier.toStaff(NotificationType.STAFF_PHOTO_WITHDRAWN, String.format(
                "【撤回照片分享】%s%n顧客：%s%n請停止分享這隻毛孩的美容照片，並刪除已經分享的照片。",
                pet.getName(), pet.getOwner().getName()));
    }
}
