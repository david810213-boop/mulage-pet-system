package com.petgrooming.pet_system.service;

import static com.petgrooming.pet_system.support.TestData.bookingRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.dto.CancelAppointmentRequest;
import com.petgrooming.pet_system.dto.CreateTopUpRequest;
import com.petgrooming.pet_system.dto.NotificationSettingsRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.NotificationRecipientMode;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.StoreSupply;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.notification.LineMessagingService;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.NotificationSettingRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** LINE 通知的開關與對象、三種新增的通知、洗劑庫存不足只通知一次。 */
class LineNotificationSettingTest extends IntegrationTestBase {

    private static final LocalTime NOON = LocalTime.of(12, 0);

    @MockitoBean private LineMessagingService line;

    @Autowired private NotificationSettingService settingService;
    @Autowired private NotificationSettingRepository settingRepository;
    @Autowired private AppointmentService appointmentService;
    @Autowired private AppointmentCheckInService checkInService;
    @Autowired private AppointmentNotificationService appointmentNotificationService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private TopUpService topUpService;
    @Autowired private StoreSupplyService supplyService;
    @Autowired private UserRepository userRepository;
    @Autowired private TestData testData;

    private User admin;
    private User staff;
    private User customer;

    @BeforeEach
    void setUp() {
        settingRepository.deleteAll();
        admin = bindNotify(testData.admin());
        staff = bindNotify(testData.staff());
        customer = testData.customer();
        customer.setLineUserId("C" + UUID.randomUUID());
        customer = userRepository.save(customer);
    }

    @AfterEach
    void resetSettings() {
        settingRepository.deleteAll();
    }

    @Test
    void 預設新預約與儲值申請只發給管理員() {
        book(testData.openFutureDate());
        topUp();

        verify(line).pushText(eq(admin.getNotifyLineUserId()), contains("【新預約通知】"));
        verify(line).pushText(eq(admin.getNotifyLineUserId()), contains("【儲值申請待審核】"));
        verify(line, never()).pushText(eq(staff.getNotifyLineUserId()), anyString());
    }

    @Test
    void 可以關閉或改成指定人員() {
        save(row(NotificationType.STAFF_NEW_BOOKING, true, NotificationRecipientMode.SELECTED, staff.getId()),
                row(NotificationType.STAFF_TOP_UP_SUBMITTED, false, NotificationRecipientMode.ADMINS));

        book(testData.openFutureDate());
        topUp();

        verify(line).pushText(eq(staff.getNotifyLineUserId()), contains("【新預約通知】"));
        verify(line, never()).pushText(eq(admin.getNotifyLineUserId()), anyString());
    }

    @Test
    void 指定人員沒勾人不能儲存_訂金通知不能關閉() {
        assertThatThrownBy(() -> save(row(NotificationType.STAFF_NEW_BOOKING, true,
                NotificationRecipientMode.SELECTED))).isInstanceOf(BusinessException.class);

        assertThat(save(row(NotificationType.DEPOSIT_REQUESTED, false, null))).isEmpty();
        assertThat(settingService.isEnabled(NotificationType.DEPOSIT_REQUESTED)).isTrue();
    }

    @Test
    void 沒有變動不寫入_有變動回傳說明() {
        assertThat(save(row(NotificationType.STAFF_LOW_STOCK, true, NotificationRecipientMode.ALL_STAFF))).isEmpty();
        assertThat(settingRepository.findByType(NotificationType.STAFF_LOW_STOCK)).isEmpty();

        assertThat(save(row(NotificationType.STAFF_LOW_STOCK, true, NotificationRecipientMode.ADMINS)))
                .containsExactly("店用洗劑庫存不足：開（只有管理員（店長））");
    }

    @Test
    void 店家取消通知顧客_顧客自己取消不通知自己() {
        AppointmentResponse byStore = book(testData.openFutureDate());
        AppointmentResponse byCustomer = book(testData.openFutureDate());
        clearInvocations(line);

        CancelAppointmentRequest req = new CancelAppointmentRequest();
        req.setStoreCause(true);
        appointmentService.cancel(byStore.getId(), req, staff.getUsername());
        verify(line).pushText(eq(customer.getLineUserId()), contains("的預約已因店家因素取消"));

        clearInvocations(line);
        appointmentService.cancel(byCustomer.getId(), new CancelAppointmentRequest(), customer.getUsername());
        verify(line, never()).pushText(eq(customer.getLineUserId()), anyString());
        verify(line).pushText(eq(admin.getNotifyLineUserId()), contains("【顧客取消預約】"));
    }

    @Test
    void 預約時間已過才取消不通知顧客() {
        Appointment a = appointment(book(testData.openFutureDate()));
        LocalDateTime past = LocalDateTime.now().minusDays(1);
        a.setDate(past.toLocalDate());
        clearInvocations(line);

        appointmentNotificationService.sendStoreCancelled(a, false);

        verify(line, never()).pushText(anyString(), anyString());
    }

    @Test
    void 美容完成通知預設關閉_開啟後才發() {
        endService(book(testData.openFutureDate()));
        verify(line, never()).pushText(eq(customer.getLineUserId()), contains("美容完成"));
        assertThat(settingService.endServiceDoneText()).contains("請自行通知家長來接");

        save(row(NotificationType.SERVICE_COMPLETED, true, null));
        endService(book(testData.openFutureDate()));
        verify(line).pushText(eq(customer.getLineUserId()), contains("美容完成"));
        assertThat(settingService.endServiceDoneText()).contains("已用 LINE 通知家長");
    }

    @Test
    void 關閉前一天提醒後_確認訊息不再承諾會提醒_排程也不發() {
        Appointment a = appointment(book(testData.openFutureDate()));
        appointmentNotificationService.sendConfirmedNotify(a);
        verify(line).pushText(eq(customer.getLineUserId()), contains("預約前一天將再次傳送訊息提醒您"));

        save(row(NotificationType.TOMORROW_REMINDER, false, null));
        clearInvocations(line);
        a.setStatus(AppointmentStatus.CONFIRMED);
        a.setDate(LocalDate.now().plusDays(1));
        appointmentRepository.save(a);

        appointmentNotificationService.sendConfirmedNotify(a);
        verify(line).pushText(eq(customer.getLineUserId()),
                argThat(t -> t.contains("如24小時內臨時取消") && !t.contains("預約前一天將再次")));
        clearInvocations(line);
        appointmentNotificationService.sendTomorrowReminders();
        verify(line, never()).pushText(eq(customer.getLineUserId()), anyString());
        assertThat(appointmentRepository.findById(a.getId()).orElseThrow().isReminderSent()).isFalse();
    }

    @Test
    void 洗劑庫存不足只通知一次_補貨後重新計算() {
        String name = "測試洗劑" + UUID.randomUUID().toString().substring(0, 6);
        StoreSupply supply = supplyService.create(name, 6, 5, 100);

        supplyService.recordUsage(supply.getId(), 1, staff.getUsername(), null);
        supplyService.recordUsage(supply.getId(), 1, staff.getUsername(), null);
        verify(line, times(1)).pushText(eq(staff.getNotifyLineUserId()), contains(name));
        verify(line, times(1)).pushText(eq(admin.getNotifyLineUserId()), contains(name));

        supplyService.restock(supply.getId(), 10);
        supplyService.recordUsage(supply.getId(), 10, staff.getUsername(), null);
        verify(line, times(2)).pushText(eq(staff.getNotifyLineUserId()), contains(name));
    }

    private User bindNotify(User u) {
        u.setNotifyLineUserId("S" + UUID.randomUUID());
        return userRepository.save(u);
    }

    private AppointmentResponse book(LocalDate date) {
        return appointmentService.book(bookingRequest(testData.dog(customer).getId(), date, NOON),
                customer.getUsername());
    }

    private Appointment appointment(AppointmentResponse res) {
        return appointmentRepository.findWithUserByStatus(res.getStatus()).stream()
                .filter(a -> a.getId().equals(res.getId())).findFirst().orElseThrow();
    }

    private void endService(AppointmentResponse res) {
        Appointment a = appointment(res);
        a.setStatus(AppointmentStatus.IN_PROGRESS);
        appointmentRepository.save(a);
        checkInService.endService(a.getId(), staff.getUsername());
    }

    private void topUp() {
        CreateTopUpRequest req = new CreateTopUpRequest();
        req.setAmount(8000);
        req.setLastFiveDigits("12345");
        topUpService.submit(customer.getUsername(), req);
    }

    private List<String> save(NotificationSettingsRequest.Row... rows) {
        NotificationSettingsRequest req = new NotificationSettingsRequest();
        req.setRows(Arrays.asList(rows));
        return settingService.update(req, admin.getUsername());
    }

    private static NotificationSettingsRequest.Row row(NotificationType type, boolean enabled,
                                                       NotificationRecipientMode mode, Long... userIds) {
        NotificationSettingsRequest.Row row = new NotificationSettingsRequest.Row();
        row.setType(type);
        row.setEnabled(enabled);
        row.setRecipientMode(mode);
        row.setRecipientUserIds(List.of(userIds));
        return row;
    }
}
