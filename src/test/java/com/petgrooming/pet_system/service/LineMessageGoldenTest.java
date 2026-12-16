package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

import com.petgrooming.pet_system.dto.AppointmentRequest;
import com.petgrooming.pet_system.dto.CreateTopUpRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.DepositPayment;
import com.petgrooming.pet_system.model.NotificationSetting;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.StoreSupply;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.notification.LineMessagingService;
import com.petgrooming.pet_system.notification.LineMessagingService.QuotaUsage;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.NotificationSettingRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 訊息對照測試：每一則 LINE 通知的完整文字，預期內容放在 src/test/resources/golden/line/*.txt。
 *
 * 用途是重構安全網：多店家版把店名與文案改成可設定後，現有店家收到的訊息一個字都不能變。
 * 店家要求改文案時，同一個 PR 一起改對應的文字檔。
 *
 * 收件員工用管理員，因為店內通知可能只設定發給管理員。
 */
class LineMessageGoldenTest extends IntegrationTestBase {

    private static final LocalDate DAY = LocalDate.of(2099, 6, 1);
    private static final LocalTime LAST_PICKUP = LocalTime.of(19, 30);
    private static final int PICKUP_HOURS = 2;

    @MockitoBean private LineMessagingService line;

    @Autowired private AppointmentNotificationService notifications;
    @Autowired private StoreSupplyService supplyService;
    @Autowired private AppointmentCheckInService checkInService;
    @Autowired private WalkInOrderCheckService walkInOrderCheckService;
    @Autowired private TopUpService topUpService;
    @Autowired private MessageTemplateService messageTemplateService;
    @Autowired private NotificationSettingRepository settingRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private UserService userService;
    @Autowired private TestData testData;

    private User admin;
    private User customer;

    @BeforeEach
    void setUp() {
        settingRepository.deleteAll();
        admin = testData.admin();
        admin.setNotifyLineUserId("S" + UUID.randomUUID());
        admin = userRepository.save(admin);
        customer = testData.customer();
        customer.setName("王小明");
        customer.setLineUserId("C" + UUID.randomUUID());
        customer = userRepository.save(customer);
    }

    @AfterEach
    void resetSettings() {
        settingRepository.deleteAll();
    }

    // ── 發給顧客 ─────────────────────────────────────────────────────────

    @Test
    void bookingConfirmed() throws IOException {
        notifications.sendConfirmedNotify(appointment(DAY, AppointmentStatus.CONFIRMED));
        assertThat(toCustomer()).isEqualTo(golden("booking-confirmed"));
    }

    @Test
    void tomorrowReminder() throws IOException {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        appointment(tomorrow, AppointmentStatus.CONFIRMED);
        notifications.sendTomorrowReminders();
        assertThat(toCustomer()).isEqualTo(golden("tomorrow-reminder").replace("{date}", tomorrow.toString()));
    }

    @Test
    void rescheduled() throws IOException {
        notifications.sendRescheduled(appointment(DAY, AppointmentStatus.CONFIRMED));
        assertThat(toCustomer()).isEqualTo(golden("rescheduled"));
    }

    @Test
    void storeCancelled() throws IOException {
        Appointment a = appointment(DAY, AppointmentStatus.CANCELLED);
        notifications.sendStoreCancelled(a, false);
        assertThat(toCustomer()).isEqualTo(golden("store-cancelled"));

        clearInvocations(line);
        notifications.sendStoreCancelled(a, true);
        assertThat(toCustomer()).isEqualTo(golden("store-cancelled-store-cause"));
    }

    @Test
    void serviceCompletedTextByFinishTime() throws IOException {
        assertThat(pickupNotice(LocalTime.of(14, 0))).isEqualTo(serviceCompleted("2 小時內"));
        assertThat(pickupNotice(LocalTime.of(18, 55))).isEqualTo(serviceCompleted("今天 19:30 前"));
        assertThat(pickupNotice(LocalTime.of(19, 30))).isEqualTo(serviceCompleted("收到通知後盡快"));
    }

    @Test
    void serviceCompletedFromAppointmentAndWalkInOrder() throws IOException {
        // 這則通知預設關閉，要開啟才會發
        NotificationSetting setting = new NotificationSetting();
        setting.setType(NotificationType.SERVICE_COMPLETED);
        setting.setEnabled(true);
        settingRepository.save(setting);

        LocalTime before = LocalTime.now();
        checkInService.endService(appointment(DAY, AppointmentStatus.IN_PROGRESS).getId(), admin.getUsername());
        assertServiceCompletedSince(before);

        clearInvocations(line);
        WalkInOrder order = walkInOrderRepository.save(WalkInOrder.builder()
                .member(customer).petName("豆豆").totalAmount(1500).build());
        before = LocalTime.now();
        walkInOrderCheckService.endService(order.getId(), admin.getUsername());
        assertServiceCompletedSince(before);
    }

    @Test
    void depositRequested() throws IOException {
        Appointment a = appointment(DAY, AppointmentStatus.AWAITING_DEPOSIT);
        a.setDepositDueAt(LocalDateTime.of(2099, 5, 20, 18, 30));
        notifications.sendDepositRequest(a, 500);
        assertThat(toCustomer()).isEqualTo(golden("deposit-requested"));
    }

    @Test
    void depositRejected() throws IOException {
        DepositPayment payment = payment();
        payment.setRejectReason("查無此筆匯款");
        notifications.sendDepositRejected(payment);
        assertThat(toCustomer()).isEqualTo(golden("deposit-rejected"));

        clearInvocations(line);
        payment.setRejectReason(null);
        notifications.sendDepositRejected(payment);
        assertThat(toCustomer()).isEqualTo(golden("deposit-rejected-no-reason"));
    }

    @Test
    void depositExpiredTellsCustomerAndStaff() throws IOException {
        notifications.sendDepositExpired(appointment(DAY, AppointmentStatus.CANCELLED));
        assertThat(toCustomer()).isEqualTo(golden("deposit-expired"));
        assertThat(toStaff()).isEqualTo(golden("staff-deposit-expired"));
    }

    // ── 發給店內 ─────────────────────────────────────────────────────────

    @Test
    void newBookingAwaitingDeposit() throws IOException {
        Appointment a = appointment(DAY, AppointmentStatus.AWAITING_DEPOSIT);
        a.setDepositDueAt(LocalDateTime.of(2099, 5, 20, 18, 30));
        notifyBooked(a, 1000);
        assertThat(toStaff()).isEqualTo(golden("staff-new-booking-awaiting-deposit"));
    }

    @Test
    void newBookingPendingFirstVisit() throws IOException {
        Appointment a = appointment(DAY, AppointmentStatus.PENDING_CONFIRM);
        a.setFirstVisitAssessment(true);
        notifyBooked(a, 0);
        assertThat(toStaff()).isEqualTo(golden("staff-new-booking-pending"));
    }

    @Test
    void newBookingByStaff() throws IOException {
        notifyBooked(appointment(DAY, AppointmentStatus.CONFIRMED), 0);
        assertThat(toStaff()).isEqualTo(golden("staff-new-booking-staff-assisted"));
        assertThat(toCustomer()).isEqualTo(golden("booking-confirmed"));
    }

    @Test
    void newBookingSameDay() throws IOException {
        LocalDate today = LocalDate.now();
        notifyBooked(appointment(today, AppointmentStatus.CONFIRMED), 0);
        assertThat(toStaff()).isEqualTo(golden("staff-new-booking-same-day").replace("{date}", today.toString()));
    }

    @Test
    void customerCancelled() throws IOException {
        Appointment a = appointment(DAY, AppointmentStatus.CANCELLED);
        a.setCancelReason("臨時有事");
        notifications.notifyStaffCustomerCancelled(a);
        assertThat(toStaff()).isEqualTo(golden("staff-customer-cancelled"));

        clearInvocations(line);
        a.setCancelReason(" ");
        notifications.notifyStaffCustomerCancelled(a);
        assertThat(toStaff()).isEqualTo(golden("staff-customer-cancelled").replace("臨時有事", "未填寫"));
    }

    @Test
    void depositSubmitted() throws IOException {
        notifications.notifyStaffDepositSubmitted(payment());
        assertThat(toStaff()).isEqualTo(golden("staff-deposit-submitted"));
    }

    @Test
    void topUpSubmitted() throws IOException {
        submitTopUp("12345");
        assertThat(toStaff()).isEqualTo(golden("staff-top-up-submitted"));

        clearInvocations(line);
        submitTopUp(null);
        assertThat(toStaff()).isEqualTo(golden("staff-top-up-submitted").replace("12345", "未填寫"));
    }

    @Test
    void lowStock() throws IOException {
        String name = "對照洗劑" + UUID.randomUUID().toString().substring(0, 6);
        StoreSupply supply = supplyService.create(name, 6, 5, 100);
        supplyService.recordUsage(supply.getId(), 1, admin.getUsername(), null);
        assertThat(toStaff()).isEqualTo(golden("staff-low-stock").replace("{name}", name));
    }

    @Test
    void lineQuota() throws IOException {
        // 另外建一個物件：容器裡的那個會記住本月已經通知過，影響其他測試
        new LinePushQuotaAlertService(line, userService).alertIfNeeded(new QuotaUsage(2700, 3000));
        assertThat(toStaff()).isEqualTo(golden("staff-line-quota"));
    }

    // ── 輔助方法 ─────────────────────────────────────────────────────────

    private Appointment appointment(LocalDate date, AppointmentStatus status) {
        return appointmentRepository.save(Appointment.builder()
                .user(customer).petName("豆豆").petType("DOG")
                .date(date).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .selectedItems(new ArrayList<>()).totalAmount(1500).paid(false).status(status)
                .build());
    }

    private void notifyBooked(Appointment a, int depositDue) {
        AppointmentRequest req = new AppointmentRequest();
        req.setDate(a.getDate());
        req.setStartTime(a.getStartTime());
        Pet pet = new Pet();
        pet.setName(a.getPetName());
        notifications.notifyBooked(a, customer, pet, req, depositDue);
    }

    private void submitTopUp(String lastFiveDigits) {
        CreateTopUpRequest req = new CreateTopUpRequest();
        req.setAmount(8000);
        req.setLastFiveDigits(lastFiveDigits);
        topUpService.submit(customer.getUsername(), req);
    }

    private String pickupNotice(LocalTime finishedAt) {
        return messageTemplateService.render(NotificationType.SERVICE_COMPLETED,
                PickupNotice.values("豆豆", finishedAt, LAST_PICKUP, PICKUP_HOURS));
    }

    private static String serviceCompleted(String deadline) throws IOException {
        return golden("service-completed").replace("{deadline}", deadline);
    }

    /** 接回期限依「現在時間」決定，執行時剛好跨過分界的話，前後兩種期限都算對。 */
    private void assertServiceCompletedSince(LocalTime before) throws IOException {
        assertThat(toCustomer()).isIn(
                serviceCompleted(PickupNotice.deadlinePhrase(before, LAST_PICKUP, PICKUP_HOURS)),
                serviceCompleted(PickupNotice.deadlinePhrase(LocalTime.now(), LAST_PICKUP, PICKUP_HOURS)));
    }

    private DepositPayment payment() {
        return DepositPayment.builder().user(customer).appointmentDate(DAY).amount(1000)
                .lastFiveDigits("12345").build();
    }

    private String toCustomer() {
        return onlyMessageTo(customer.getLineUserId());
    }

    private String toStaff() {
        return onlyMessageTo(admin.getNotifyLineUserId());
    }

    /** 這個人收到的唯一一則訊息；收到零則或多則都算失敗。 */
    private String onlyMessageTo(String lineUserId) {
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(line, atLeast(0)).pushText(eq(lineUserId), text.capture());
        List<String> messages = text.getAllValues();
        assertThat(messages).as("發給 %s 的訊息", lineUserId).hasSize(1);
        return messages.get(0).replace("\r\n", "\n");
    }

    private static String golden(String name) throws IOException {
        try (InputStream in = LineMessageGoldenTest.class.getResourceAsStream("/golden/line/" + name + ".txt")) {
            assertThat(in).as("對照檔 %s.txt", name).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }
}
