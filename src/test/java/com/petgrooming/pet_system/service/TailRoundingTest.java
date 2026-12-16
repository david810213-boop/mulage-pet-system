package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.AppointmentDetailResponse;
import com.petgrooming.pet_system.dto.CheckoutRequest;
import com.petgrooming.pet_system.dto.DepositRequest;
import com.petgrooming.pet_system.dto.FinancialPeriodReport;
import com.petgrooming.pet_system.dto.FinancialReportResponse.DiscountSummary;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.export.FinancialReportExcel;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.TailRoundingSettingRepository;
import com.petgrooming.pet_system.repository.TransactionRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * 貓咪服務促銷去尾數：折後逐項捨去到 50 元的倍數並記為尾數折讓；狗狗、會員折扣、加購不去尾數。
 * 1200 元的貓咪美容：9 折 1080 → 實收 1050，尾數折讓 30。
 */
class TailRoundingTest extends IntegrationTestBase {

    private static final int DIAMOND = 30000; // 88 折

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private TailRoundingService tailRoundingService;
    @Autowired private TailRoundingSettingRepository settingRepository;
    @Autowired private PaymentService paymentService;
    @Autowired private WalletService walletService;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private WalkInPaymentService walkInPaymentService;
    @Autowired private AppointmentDetailService appointmentDetailService;
    @Autowired private CheckoutPreviewService checkoutPreviewService;
    @Autowired private FinancialReportService financialReportService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private TransactionTemplate transactionTemplate;

    private MockMvc mvc;
    private User staff;
    private User owner;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        tailRoundingService.setEnabled(true, "test");
        staff = testData.staff();
        owner = testData.customer();
    }

    @AfterEach
    void resetSetting() {
        settingRepository.deleteAll();
    }

    @Test
    void rewashRoundsEachServiceButNotAddOns() {
        Appointment a = recentlyBathedCat(item(1200, PerformanceCategory.BATH_CAT_S),
                item(1300, PerformanceCategory.BATH_CAT_L), item(330, PerformanceCategory.OTHER));

        // 1080 → 1050、1170 → 1150，加購 330 照原價
        assertThat(checkout(a, PaymentMethod.CASH)).isEqualTo(1050 + 1150 + 330);
        assertThat(tail(a)).isEqualTo(30 + 20);
        assertThat(detail(a).getChargedAmount()).isEqualTo(2530);
        assertThat(detail(a).getTailRounding()).isEqualTo(50);
    }

    @Test
    void exactMultipleHasNothingToRound() {
        Appointment a = recentlyBathedCat(item(1500, PerformanceCategory.BATH_CAT_S));

        assertThat(checkout(a, PaymentMethod.LINE_PAY)).isEqualTo(1350);
        assertThat(tail(a)).isZero();
    }

    @Test
    void dogFirstVisitIsNotRounded() {
        Appointment a = appointment("DOG", item(1250, PerformanceCategory.BATH_SMALL));

        assertThat(checkout(a, PaymentMethod.CASH)).isEqualTo(1125);
        assertThat(tail(a)).isNull();
    }

    @Test
    void memberDiscountIsNotRounded() {
        walletService.deposit(owner.getUsername(), deposit(DIAMOND));
        Appointment a = appointment("CAT", item(1200, PerformanceCategory.BATH_CAT_S));
        paidBath(a.getPetName(), a.getDate().minusDays(200)); // 超過 90 天，沒有回洗優惠

        assertThat(checkout(a, PaymentMethod.WALLET)).isEqualTo(1056);
        assertThat(tail(a)).isNull();
        assertThat(types(a)).containsExactly(DiscountType.MEMBER);
    }

    @Test
    void betterOfferIsChosenAfterRoundingAndWalletRefundsTheChargedAmount() {
        walletService.deposit(owner.getUsername(), deposit(DIAMOND));
        Appointment a = recentlyBathedCat(item(1200, PerformanceCategory.BATH_CAT_S));

        // 會員 88 折 1056，回洗 9 折去尾數後 1050 比較便宜
        int preview = transactionTemplate.execute(s -> checkoutPreviewService.forAppointment(owner.getUsername(),
                appointmentDetailService.getAppointmentDetail(a.getId(), owner.getUsername()).getItems(), "CAT").finalAmount());
        assertThat(preview).isEqualTo(1050);
        assertThat(paymentService.previewWalletAmount(a.getId())).isEqualTo(1050);
        assertThat(checkout(a, PaymentMethod.WALLET)).isEqualTo(1050);
        assertThat(types(a)).containsExactly(DiscountType.REWASH);
        assertThat(balance()).isEqualTo(DIAMOND - 1050);

        paymentService.refund(a.getId(), staff.getUsername());
        assertThat(balance()).isEqualTo(DIAMOND);
    }

    @Test
    void paidOrdersKeepTheirLabelWhenTheSwitchChanges() {
        walletService.deposit(owner.getUsername(), deposit(DIAMOND));
        tailRoundingService.setEnabled(false, "test");
        Appointment before = recentlyBathedCat(item(1200, PerformanceCategory.BATH_CAT_S));
        assertThat(checkout(before, PaymentMethod.WALLET)).isEqualTo(1056);

        tailRoundingService.setEnabled(true, "test");
        assertThat(types(before)).containsExactly(DiscountType.MEMBER);
        Appointment after = recentlyBathedCat(item(1200, PerformanceCategory.BATH_CAT_S));
        checkout(after, PaymentMethod.WALLET);

        tailRoundingService.setEnabled(false, "test");
        assertThat(types(after)).containsExactly(DiscountType.REWASH);
    }

    @Test
    void walkInOrderRoundsAndShowsOnBothCheckoutPages() throws Exception {
        Long id = catWalkIn(item(1200, PerformanceCategory.BATH_CAT_S));
        for (String url : List.of("/admin/walk-in-orders/" + id + "/checkout", "/m/walk-in/" + id + "/checkout")) {
            mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, staff))).andExpect(status().isOk())
                    .andExpect(content().string(containsString("已扣尾數折讓")));
        }

        var paid = walkInPaymentService.checkout(id, PaymentMethod.CASH, false, staff.getUsername());
        assertThat(paid.getChargedAmount()).isEqualTo(1050);
        assertThat(paid.getTailRounding()).isEqualTo(30);
        assertThat(paid.getItems().get(0).getAppliedDiscountType()).isEqualTo(DiscountType.FIRST_VISIT);
    }

    @Test
    void appointmentCheckoutPagesShowTheRoundedAmount() throws Exception {
        Appointment a = recentlyBathedCat(item(1200, PerformanceCategory.BATH_CAT_S));
        for (String url : List.of("/payments/checkout/" + a.getId(), "/m/appointments/" + a.getId() + "/checkout")) {
            mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, staff))).andExpect(status().isOk())
                    .andExpect(content().string(containsString("已扣尾數折讓")));
        }
    }

    @Test
    void reportCountsRevenueAfterRoundingAndKeepsTheDiscountRate() throws Exception {
        FinancialPeriodReport before = todayReport();
        checkout(recentlyBathedCat(item(1200, PerformanceCategory.BATH_CAT_S)), PaymentMethod.CASH);
        walkInPaymentService.checkout(catWalkIn(item(1200, PerformanceCategory.BATH_CAT_S)), PaymentMethod.CASH, false,
                staff.getUsername());
        FinancialPeriodReport after = todayReport();

        assertThat(after.getRevenueTotal() - before.getRevenueTotal()).isEqualTo(1050 * 2);
        assertThat(after.getTailRoundingTotal() - before.getTailRoundingTotal()).isEqualTo(30 * 2);
        // 1050／1200 是 88 折，折扣統計仍要歸在 9 折，折讓金額不含尾數折讓
        assertThat(nineOff(after)[0] - nineOff(before)[0]).isEqualTo(2);
        assertThat(nineOff(after)[1] - nineOff(before)[1]).isEqualTo(120 * 2);
        try (var workbook = FinancialReportExcel.build(after)) {
            List<String> labels = new ArrayList<>();
            workbook.getSheet("業績彙總").forEach(row -> labels.add(row.getCell(0).getStringCellValue()));
            assertThat(labels).contains("尾數折讓（業績已扣除）");
        }
    }

    @Test
    void onlyAdminCanSwitch() throws Exception {
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/tail-rounding")).param("enabled", "false"));
        assertThat(tailRoundingService.isEnabled()).isTrue();

        User admin = testData.admin();
        mvc.perform(WebLogin.as(jwtUtils, admin, post("/admin/tail-rounding")).param("enabled", "false"))
                .andExpect(redirectedUrl("/admin#tail-rounding"));
        assertThat(tailRoundingService.isEnabled()).isFalse();
        mvc.perform(get("/admin").cookie(WebLogin.cookie(jwtUtils, admin))).andExpect(status().isOk())
                .andExpect(content().string(containsString("開啟去尾數")));
    }

    // ── 輔助方法 ─────────────────────────────────────────────────────────

    private int checkout(Appointment appointment, PaymentMethod method) {
        CheckoutRequest req = new CheckoutRequest();
        req.setPaymentMethod(method);
        return paymentService.checkout(appointment.getId(), req, staff.getUsername()).getFinalAmount();
    }

    private Integer tail(Appointment appointment) {
        return transactionRepository.findByAppointmentId(appointment.getId()).orElseThrow().getTailRounding();
    }

    private AppointmentDetailResponse detail(Appointment appointment) {
        return transactionTemplate.execute(s ->
                appointmentDetailService.getAppointmentDetail(appointment.getId(), owner.getUsername()));
    }

    private List<DiscountType> types(Appointment appointment) {
        return detail(appointment).getItems().stream()
                .map(AppointmentDetailResponse.DetailItem::getAppliedDiscountType).toList();
    }

    private int balance() {
        return walletService.getWallet(owner.getUsername()).getBalance();
    }

    private FinancialPeriodReport todayReport() {
        LocalDate today = FinancialReportService.today();
        return financialReportService.getPeriodReport(new FinancialReportService.Period("custom", "x", today, today));
    }

    /** 9 折的筆數與折讓金額。 */
    private static int[] nineOff(FinancialPeriodReport report) {
        return report.getDiscounts().stream().filter(d -> d.getPercent() == 90).findFirst()
                .map((DiscountSummary d) -> new int[] {d.getOrderCount(), d.getDiscountAmount()})
                .orElse(new int[] {0, 0});
    }

    /** 30 天前洗過澡、有回洗優惠的貓。 */
    private Appointment recentlyBathedCat(GroomingItem... items) {
        Appointment a = appointment("CAT", items);
        paidBath(a.getPetName(), a.getDate().minusDays(30));
        return a;
    }

    private Appointment appointment(String petType, GroomingItem... items) {
        int total = List.of(items).stream().mapToInt(i -> i.getPrice().intValue()).sum();
        return appointmentRepository.save(Appointment.builder()
                .user(owner).petName("尾數毛孩" + UUID.randomUUID().toString().substring(0, 6)).petType(petType)
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .selectedItems(new ArrayList<>(List.of(items)))
                .totalAmount(total).paid(false).status(AppointmentStatus.IN_PROGRESS)
                .checkinOrderConfirmed(true).serviceEndedDone(true).finalCheckDone(true).build());
    }

    private void paidBath(String petName, LocalDate date) {
        appointmentRepository.save(Appointment.builder()
                .user(owner).petName(petName).petType("CAT")
                .date(date).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .selectedItems(new ArrayList<>(List.of(item(1000, PerformanceCategory.BATH_CAT_S))))
                .totalAmount(1000).paid(true).status(AppointmentStatus.COMPLETED).build());
    }

    /** 第一次來的貓，現場單已核對、等結帳。 */
    private Long catWalkIn(GroomingItem item) {
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(item.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(owner.getUsername());
        req.setPetName(testData.cat(owner).getName());
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        Long id = walkInOrderService.create(req, staff.getUsername()).getId();
        WalkInOrder order = walkInOrderRepository.findById(id).orElseThrow();
        order.setServiceEndedDone(true);
        order.setFinalCheckDone(true);
        walkInOrderRepository.save(order);
        return id;
    }

    private GroomingItem item(int price, PerformanceCategory category) {
        String code = "T" + UUID.randomUUID().toString().substring(0, 8);
        return groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("尾數測試項目" + code).price((double) price).points(1.0)
                .performanceCategory(category).build());
    }

    private static DepositRequest deposit(int amount) {
        DepositRequest req = new DepositRequest();
        req.setAmount(amount);
        return req;
    }
}
