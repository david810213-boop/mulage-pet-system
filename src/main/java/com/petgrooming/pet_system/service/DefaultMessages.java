package com.petgrooming.pet_system.service;

import static com.petgrooming.pet_system.enums.MessageVariable.CANCEL_CAUSE;
import static com.petgrooming.pet_system.enums.MessageVariable.DATE;
import static com.petgrooming.pet_system.enums.MessageVariable.DEPOSIT_AMOUNT;
import static com.petgrooming.pet_system.enums.MessageVariable.DEPOSIT_DUE;
import static com.petgrooming.pet_system.enums.MessageVariable.FULL_DATE;
import static com.petgrooming.pet_system.enums.MessageVariable.PET_NAME;
import static com.petgrooming.pet_system.enums.MessageVariable.PICKUP_DEADLINE;
import static com.petgrooming.pet_system.enums.MessageVariable.REJECT_REASON;
import static com.petgrooming.pet_system.enums.MessageVariable.REMINDER_NOTICE;
import static com.petgrooming.pet_system.enums.MessageVariable.TIME;

import com.petgrooming.pet_system.enums.MessageVariable;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.exception.BusinessException;
import java.util.List;

/**
 * 顧客通知的預設文案與可用的變數。店家沒改過的通知用這裡的文字，所以只能寫每家店都適用的內容，
 * 某一家店的店規（停車、逾時費用等）要存在那家店的 message_template，見 docs/adr/0017-message-template.md。
 * 裝飾符號用 Java Unicode 逃逸序列寫，避免存檔時位元組被弄壞（見 CLAUDE.md 第四節）。
 */
final class DefaultMessages {

    private static final String BOOKING_CONFIRMED = """
            【{storeName}】
            〔✓ 預約確認〕
            {date}  {time}
            {petName}的美容預約已確認 ♡
            {reminderNotice}

            接回時間
            美容完成後請於 {pickupHours} 小時內接回，最晚 {lastPickupTime} 前。

            如需改期或取消，請提前聯繫官方 LINE 客服。
            期待與您和寶貝相見 ♡""";

    private static final String TOMORROW_REMINDER = """
            【{storeName}】
            🔔 預約提醒 🔔
            明天 {date} {time}
            {petName}有美容預約，請記得準時到店。
            如需改期，請儘早聯繫官方 LINE 客服。
            明天見 ♡""";

    private static final String RESCHEDULED = """
            【{storeName}】
            {petName}的預約已改期為 {date} {time}
            已付的訂金將保留至新的預約日期。""";

    private static final String STORE_CANCELLED = """
            【{storeName}】
            {petName} {date} {time} 的預約已{cancelCause}取消。
            如需重新預約或有任何疑問，歡迎聯繫官方 LINE 客服。""";

    private static final String SERVICE_COMPLETED = """
            【{storeName}】
            𓂃 ✦ 美容完成 ✦ 𓂃
            {petName}的美容服務完成囉 ɞ
            再麻煩家長於 {pickupDeadline}
            前來接寶貝回家 ♡""";

    private static final String DEPOSIT_REQUESTED = """
            【{storeName}】
            已收到{petName} {date} {time} 的預約申請。
            依預約須知，本次預約需預付訂金 NT${depositAmount}，
            請於 {depositDue} 前完成匯款，並在「我的預約」填寫匯款帳號後五碼。
            確認收到訂金後，預約即成立；逾期未付款，預約將自動取消。
            訂金將於當日服務結帳時折抵消費金額。""";

    private static final String DEPOSIT_REJECTED = """
            【{storeName}】
            {date} 預約的訂金匯款核對未通過{rejectReason}。
            請確認匯款資訊後重新填寫，或聯繫官方 LINE 客服。""";

    private static final String DEPOSIT_EXPIRED = """
            【{storeName}】
            {petName} {date} {time} 的預約因未於期限內收到訂金，已自動取消。
            如仍需預約，歡迎重新預約或聯繫官方 LINE 客服。""";

    private DefaultMessages() {
    }

    static String text(NotificationType type) {
        return switch (type) {
            case BOOKING_CONFIRMED -> BOOKING_CONFIRMED;
            case TOMORROW_REMINDER -> TOMORROW_REMINDER;
            case RESCHEDULED -> RESCHEDULED;
            case STORE_CANCELLED -> STORE_CANCELLED;
            case SERVICE_COMPLETED -> SERVICE_COMPLETED;
            case DEPOSIT_REQUESTED -> DEPOSIT_REQUESTED;
            case DEPOSIT_REJECTED -> DEPOSIT_REJECTED;
            case DEPOSIT_EXPIRED -> DEPOSIT_EXPIRED;
            default -> throw notEditable(type);
        };
    }

    /** 這則通知專屬的變數，不含每一則都能用的店家資料。 */
    static List<MessageVariable> variables(NotificationType type) {
        return switch (type) {
            case BOOKING_CONFIRMED -> List.of(PET_NAME, DATE, FULL_DATE, TIME, REMINDER_NOTICE);
            case TOMORROW_REMINDER, RESCHEDULED, DEPOSIT_EXPIRED -> List.of(PET_NAME, DATE, FULL_DATE, TIME);
            case STORE_CANCELLED -> List.of(PET_NAME, DATE, FULL_DATE, TIME, CANCEL_CAUSE);
            case SERVICE_COMPLETED -> List.of(PET_NAME, PICKUP_DEADLINE);
            case DEPOSIT_REQUESTED -> List.of(PET_NAME, DATE, FULL_DATE, TIME, DEPOSIT_AMOUNT, DEPOSIT_DUE);
            case DEPOSIT_REJECTED -> List.of(DATE, FULL_DATE, REJECT_REASON);
            default -> throw notEditable(type);
        };
    }

    /** 一定要留在文案裡的變數：少了金額或期限，顧客會錯過付款而被自動取消預約。 */
    static List<MessageVariable> required(NotificationType type) {
        return type == NotificationType.DEPOSIT_REQUESTED ? List.of(DEPOSIT_AMOUNT, DEPOSIT_DUE) : List.of();
    }

    private static BusinessException notEditable(NotificationType type) {
        return new BusinessException("「" + type.getLabel() + "」不是顧客通知，沒有可編輯的文案");
    }
}
