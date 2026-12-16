package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.AppointmentRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.MessageVariable;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.DepositPayment;
import com.petgrooming.pet_system.model.GroomingItem; // ⚡ 確保引入的是你動態管理的 Entity 類別
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.notification.NotificationService;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository; // ⚡ 注入 Repository 來查資料庫
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 預約的 LINE 通知：新預約通知店家與員工、預約確認通知、前一天提醒（每天 19:00 排程）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentNotificationService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("M/d");
    private static final DateTimeFormatter DUE_FMT = DateTimeFormatter.ofPattern("M/d HH:mm");

    private final AppointmentRepository appointmentRepository;
    private final NotificationService notificationService;
    private final LineNotifier lineNotifier;
    private final NotificationSettingService notificationSettingService;
    private final GoogleCalendarService googleCalendarService; // Google 日曆串接

    /**
     * 新預約通知店內（對象見「LINE 通知設定」）。當天預約與店員代客預約已直接確認，立即通知顧客並同步 Google 日曆
     * （顧客線上預約的待確認預約要等店家確認時間後，由 confirm() 通知與同步，避免日曆被還會變動的時段佔用）。
     */
    void notifyBooked(Appointment saved, User user, Pet pet, AppointmentRequest req, int depositDue) {
        notifyStaffNewBooking(saved, depositDue);
        if (saved.isAwaitingDeposit()) {
            sendDepositRequest(saved, depositDue);
        }
        notificationService.sendBookingConfirmation(user.getUsername(), pet.getName(), req.getDate(), req.getStartTime());
        notificationService.scheduleReminder(user.getUsername(), req.getDate(), req.getStartTime());
        if (saved.getStatus() == AppointmentStatus.CONFIRMED) {
            sendConfirmedNotify(saved);
            googleCalendarService.syncEvent(saved);
            appointmentRepository.save(saved); // 同步成功時會寫入 googleCalendarEventId
        }
    }

    private void notifyStaffNewBooking(Appointment appointment, int depositDue) {
        String statusText = appointment.isAwaitingDeposit() ? "（待付訂金 $" + depositDue + "）"
                : appointment.getStatus() != AppointmentStatus.CONFIRMED ? "（待確認）"
                : appointment.getDate().isEqual(LocalDate.now()) ? "（當天預約，已自動確認）" : "（代客預約，已確認）";
        String text = String.format(
                "\uD83D\uDCC5【新預約通知】%s%s\n毛孩：%s（%s）\n時間：%s %s~%s\n顧客：%s\n金額：%s",
                appointment.getPetName(), statusText,
                appointment.getPetName(), appointment.getPetType(),
                appointment.getDate(), appointment.getStartTime(), appointment.getEndTime(),
                appointment.getUser().getName(),
                appointment.isFirstVisitAssessment() && !appointment.isCheckinOrderConfirmed()
                        ? "初次・現場評估（到店後開單報價）"
                        : "$" + appointment.getTotalAmount());

        lineNotifier.toStaff(NotificationType.STAFF_NEW_BOOKING, text);
    }

    // ── 取消、改期 ────────────────────────────────────────────────────

    /** 顧客在 LINE 自行取消時通知店家，避免漏看（店家取消不用通知自己）。 */
    void notifyStaffCustomerCancelled(Appointment a) {
        lineNotifier.toStaff(NotificationType.STAFF_CUSTOMER_CANCELLED, String.format(
                "【顧客取消預約】%s%n時間：%s %s~%s%n顧客：%s%n原因：%s",
                a.getPetName(), a.getDate(), a.getStartTime(), a.getEndTime(), a.getUser().getName(),
                a.getCancelReason() == null || a.getCancelReason().isBlank() ? "未填寫" : a.getCancelReason()));
    }

    /**
     * 店家取消時通知顧客。預約時間已經過了的不發：那是店員事後整理沒到店的預約，不是臨時取消。
     * 取消原因由店員自由填寫，可能是內部說明，所以不放進訊息。
     */
    void sendStoreCancelled(Appointment a, boolean storeCause) {
        if (!LocalDateTime.of(a.getDate(), a.getStartTime()).isAfter(LocalDateTime.now())) {
            return;
        }
        Map<MessageVariable, String> values = valuesOf(a);
        values.put(MessageVariable.CANCEL_CAUSE, storeCause ? "因店家因素" : "");
        lineNotifier.toCustomer(NotificationType.STORE_CANCELLED, a.getUser(), values);
    }

    void sendRescheduled(Appointment a) {
        lineNotifier.toCustomer(NotificationType.RESCHEDULED, a.getUser(), valuesOf(a));
    }

    // ── 預約訂金 ──────────────────────────────────────────────────────

    void sendDepositRequest(Appointment a, int amount) {
        Map<MessageVariable, String> values = valuesOf(a);
        values.put(MessageVariable.DEPOSIT_AMOUNT, String.valueOf(amount));
        values.put(MessageVariable.DEPOSIT_DUE, a.getDepositDueAt() == null ? "期限" : a.getDepositDueAt().format(DUE_FMT));
        lineNotifier.toCustomer(NotificationType.DEPOSIT_REQUESTED, a.getUser(), values);
    }

    void notifyStaffDepositSubmitted(DepositPayment p) {
        lineNotifier.toStaff(NotificationType.STAFF_DEPOSIT_SUBMITTED, String.format(
                "【訂金待核帳】%s%n預約日期：%s%n金額：$%d%n匯款後五碼：%s",
                p.getUser().getName(), p.getAppointmentDate(), p.getAmount(), p.getLastFiveDigits()));
    }

    void sendDepositRejected(DepositPayment p) {
        Map<MessageVariable, String> values = dateValues(p.getAppointmentDate());
        values.put(MessageVariable.REJECT_REASON, p.getRejectReason() == null ? "" : "：" + p.getRejectReason());
        lineNotifier.toCustomer(NotificationType.DEPOSIT_REJECTED, p.getUser(), values);
    }

    void sendDepositExpired(Appointment a) {
        lineNotifier.toCustomer(NotificationType.DEPOSIT_EXPIRED, a.getUser(), valuesOf(a));
        lineNotifier.toStaff(NotificationType.STAFF_DEPOSIT_EXPIRED, String.format(
                "【逾期未付訂金，已自動取消】%s%n時間：%s %s%n顧客：%s",
                a.getPetName(), a.getDate(), a.getStartTime(), a.getUser().getName()));
    }

    /** 預約確認通知，供「店家點確認」與「當日臨時預約自動確認」共用。 */
    void sendConfirmedNotify(Appointment saved) {
        lineNotifier.toCustomer(NotificationType.BOOKING_CONFIRMED, saved.getUser(), valuesOf(saved));
    }

    // ── 每天 19:00 自動掃描「隔天」預約，發送前一日提醒 ─────────────
    // 只提醒狀態已是 CONFIRMED 的預約（PENDING_CONFIRM 代表店家還沒確認最後時間，
    // 不適合先跟會員說「明天請準時到場」）。
    // 當天現場開單／臨時預約因為在 book() 建立當下就已經直接送出確認通知（見 sendConfirmedNotify
    // 於 isSameDayBooking 分支的呼叫），日期本來就不會等於「明天」，天然不會被這支排程重複提醒到。
    // reminderSent 旗標避免同一筆預約被排程重複發送（例如當天系統重啟造成 cron 觸發兩次）。
    @Scheduled(cron = "0 0 19 * * *", zone = "Asia/Taipei")
    @Transactional
    public void sendTomorrowReminders() {
        // 關閉時不標記 reminderSent，重新開啟後隔天的預約照常提醒
        if (!notificationSettingService.isEnabled(NotificationType.TOMORROW_REMINDER)) {
            log.info("[需求13-前日提醒] 店家已關閉前一天提醒，略過");
            return;
        }
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        List<Appointment> targets = appointmentRepository
                .findByDateAndReminderSentFalseAndStatus(tomorrow, AppointmentStatus.CONFIRMED);

        if (targets.isEmpty()) {
            log.info("[需求13-前日提醒] {} 沒有待提醒的預約", tomorrow);
            return;
        }

        for (Appointment appointment : targets) {
            lineNotifier.toCustomer(NotificationType.TOMORROW_REMINDER, appointment.getUser(), valuesOf(appointment));
            appointment.setReminderSent(true);
            appointmentRepository.save(appointment);
        }
        log.info("[需求13-前日提醒] 已處理 {} 筆 {} 的預約提醒", targets.size(), tomorrow);
    }

    // ── 文案變數 ──────────────────────────────────────────────────────

    private static Map<MessageVariable, String> valuesOf(Appointment a) {
        Map<MessageVariable, String> values = dateValues(a.getDate());
        values.put(MessageVariable.PET_NAME, a.getPetName());
        values.put(MessageVariable.TIME, String.valueOf(a.getStartTime()));
        return values;
    }

    private static Map<MessageVariable, String> dateValues(LocalDate date) {
        Map<MessageVariable, String> values = new EnumMap<>(MessageVariable.class);
        values.put(MessageVariable.DATE, date.format(DATE_FMT));
        values.put(MessageVariable.FULL_DATE, date.toString());
        return values;
    }
}
