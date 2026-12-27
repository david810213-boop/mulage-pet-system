package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.within;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.dto.CheckoutRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.RetailReportView;
import com.petgrooming.pet_system.dto.StaffKpiReport;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.RetailSaleSource;
import com.petgrooming.pet_system.exception.InventoryException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.OperationLog;
import com.petgrooming.pet_system.model.RetailProduct;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.OperationLogRepository;
import com.petgrooming.pet_system.repository.RetailProductRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StreamUtils;
import org.springframework.web.context.WebApplicationContext;

/** 員工 KPI：代客預約操作人、初體驗接待人與純服務客單價、零售必選經手人、權限與舊資料補登。 */
class StaffKpiTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private StaffKpiService staffKpiService;
    @Autowired private RetailReportService retailReportService;
    @Autowired private AppointmentService appointmentService;
    @Autowired private PaymentService paymentService;
    @Autowired private PerformanceService performanceService;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private WalkInPaymentService walkInPaymentService;
    @Autowired private RetailSalesService retailSalesService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private AppointmentItemRepository appointmentItemRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private RetailProductRepository retailProductRepository;
    @Autowired private OperationLogRepository operationLogRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private TestData testData;

    private MockMvc mvc;
    private User staff;
    private User member;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        staff = testData.staff();
        member = testData.customer();
    }

    // ── 代客預約 ─────────────────────────────────────────────────────────

    @Test
    void staffBookingCountsOnTheDayItWasMadeWhateverTheResult() {
        LocalDate day = testData.openFutureDate();
        Long paid = book(day, LocalTime.of(11, 0), true).getId();
        Long cancelled = book(day, LocalTime.of(14, 0), true).getId();
        appointmentService.book(TestData.bookingRequest(testData.cat(member).getId(), day, LocalTime.of(16, 30)),
                member.getUsername()); // 顧客自己預約不算
        setResult(paid, true, AppointmentStatus.COMPLETED);

        LocalDate today = LocalDate.now();
        StaffKpiReport.StaffRow before = row(staffKpiService.report(today, today), staff);
        assertThat(before.bookings()).isEqualTo(new StaffKpiReport.Bookings(1, 1, 0));

        setResult(cancelled, false, AppointmentStatus.CANCELLED);
        StaffKpiReport report = staffKpiService.report(today, today);
        assertThat(row(report, staff).bookings()).isEqualTo(new StaffKpiReport.Bookings(1, 0, 1));
        assertThat(row(report, staff).bookings().total()).as("取消的也算一筆").isEqualTo(2);
        assertThat(report.bookings().stream().filter(b -> staff.getId().equals(b.staffId()))).hasSize(2)
                .allMatch(b -> b.date().equals(day));
        assertThat(row(staffKpiService.report(day, day), staff).bookings().total()).as("不看客人要來的日期").isZero();
    }

    // ── 初體驗 ───────────────────────────────────────────────────────────

    @Test
    void firstVisitGoesToTheReceiverAndExcludesRetail() {
        LocalDate today = LocalDate.now();
        // 預約：洗澡 1000（首次 9 折）＋零售 300，由 staff 接進
        PetResponse cat = testData.cat(member);
        Appointment a = appointment(cat.getName(), "CAT");
        checkinItem(a, item(PerformanceCategory.BATH_CAT_S), 1000);
        retailItem(a, 300);
        performanceService.addRecord(staff.getId(), a.getId(), PerformanceCategory.CHECKIN, 5.0, today, "接待入場");
        pay(a);
        // 現場單：狗 1000（首次 9 折），由 staff 開單
        Long order = walkIn(testData.dog(member).getName(), item(PerformanceCategory.BATH_SMALL));
        walkInPaymentService.checkout(order, PaymentMethod.CASH, staff.getUsername());
        // 同一隻貓第二次來就不算
        Appointment again = appointment(cat.getName(), "CAT");
        checkinItem(again, item(PerformanceCategory.TRIM), 700);
        performanceService.addRecord(staff.getId(), again.getId(), PerformanceCategory.CHECKIN, 5.0, today, "接待入場");
        pay(again);

        StaffKpiReport.StaffRow row = row(staffKpiService.report(today, today), staff);

        assertThat(row.firstVisitCat()).isEqualTo(new StaffKpiReport.Ticket(1, 900));
        assertThat(row.firstVisitDog()).isEqualTo(new StaffKpiReport.Ticket(1, 900));
        assertThat(row.firstVisit().count()).isEqualTo(2);
        assertThat(row.firstVisit().average()).isEqualTo(900);
        assertThat(appointmentRepository.findById(again.getId()).orElseThrow().getFirstVisit()).isFalse();
    }

    @Test
    void ordersWithoutKnownPetOrServiceAreNotJudged() {
        Long unknownPet = walkIn("沒有建檔的毛孩", item(PerformanceCategory.BATH_SMALL));
        walkInPaymentService.checkout(unknownPet, PaymentMethod.CASH, staff.getUsername());
        Long retailOnly = retailOrder(testData.dog(member).getName(), product());
        walkInPaymentService.checkout(retailOnly, PaymentMethod.CASH, staff.getUsername());

        assertThat(walkInOrderRepository.findById(unknownPet).orElseThrow().getFirstVisit()).isNull();
        assertThat(walkInOrderRepository.findById(retailOnly).orElseThrow().getFirstVisit()).isNull();
    }

    @Test
    void averageIsBlankWithoutOrders() {
        assertThat(new StaffKpiReport.Ticket(0, 0).average()).isNull();
        assertThat(new StaffKpiReport.Ticket(3, 1000).average()).isEqualTo(333);
    }

    // ── 零售必選經手人 ────────────────────────────────────────────────────

    @Test
    void checkoutNeedsASellerOrAnExplicitNobody() throws Exception {
        RetailProduct oil = product();
        Long order = retailOrder(testData.dog(member).getName(), oil);

        assertThatThrownBy(() -> retailSalesService.assignSellersAtCheckout(RetailSaleSource.WALK_IN, order,
                List.of(oil.getId()), List.of(""))).isInstanceOf(InventoryException.class).hasMessageContaining("無人推薦");
        assertThatThrownBy(() -> retailSalesService.assignSellersAtCheckout(RetailSaleSource.WALK_IN, order, null, null))
                .isInstanceOf(InventoryException.class);
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/walk-in/" + order + "/checkout"))
                        .param("paymentMethod", "CASH")
                        .param("sellerProductIds", String.valueOf(oil.getId())).param("sellerStaffIds", ""))
                .andExpect(redirectedUrl("/m/walk-in/" + order + "/checkout"));
        assertThat(walkInOrderRepository.findById(order).orElseThrow().isPaid()).isFalse();

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/walk-in/" + order + "/checkout"))
                        .param("paymentMethod", "CASH")
                        .param("sellerProductIds", String.valueOf(oil.getId())).param("sellerStaffIds", "-1"))
                .andExpect(status().is3xxRedirection());
        assertThat(walkInOrderRepository.findById(order).orElseThrow().isPaid()).isTrue();

        LocalDate today = LocalDate.now();
        RetailReportView report = retailReportService.report(today, today, oil.getId(), null);
        assertThat(report.sellers()).singleElement().satisfies(s -> {
            assertThat(s.sellerName()).isEqualTo("無人推薦");
            assertThat(s.totals().personalBonus()).isZero();
            // 毛利 500 的 20% 進團體獎金池，不受提撥比例影響
            assertThat(s.totals().poolBonus()).isEqualTo(100);
        });
        assertThat(retailReportService.report(today, today, oil.getId(), RetailReportService.UNASSIGNED).lines()).isEmpty();

        // 之後補填真正的經手人，就算回那位員工
        retailSalesService.assignSeller(RetailSaleSource.WALK_IN, order, oil.getId(), staff.getId());
        assertThat(retailReportService.report(today, today, oil.getId(), null).totals())
                .satisfies(t -> {
                    assertThat(t.personalBonus()).isEqualTo(100);
                    assertThat(t.poolBonus()).isZero();
                });
        assertThat(row(staffKpiService.report(today, today), staff).retailQuantity()).isEqualTo(1);
        assertThat(row(staffKpiService.report(today, today), staff).retailRevenue()).isEqualTo(800);
    }

    // ── 頁面與權限 ───────────────────────────────────────────────────────

    @Test
    void adminSeesEveryoneAndStaffOnlyThemselves() throws Exception {
        LocalDate day = testData.openFutureDate();
        AppointmentResponse booked = book(day, LocalTime.of(11, 0), true);
        String range = "?from=" + LocalDate.now() + "&to=" + LocalDate.now();
        User admin = testData.admin();
        User other = testData.staff();

        assertThat(html(admin, "/admin/staff-kpi" + range)).contains("員工 KPI").contains(staff.getName())
                .contains(other.getName()).contains(booked.getAppointmentCode());
        mvc.perform(get("/admin/staff-kpi").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/admin/staff-kpi/export.xlsx").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().is3xxRedirection());
        assertThat(html(staff, "/admin/performance/my-kpi" + range)).contains("我的 KPI")
                .contains(booked.getAppointmentCode());
        assertThat(html(other, "/admin/performance/my-kpi" + range)).contains("我的 KPI")
                .doesNotContain(booked.getAppointmentCode()).doesNotContain(staff.getName());

        byte[] excel = mvc.perform(get("/admin/staff-kpi/export.xlsx" + range).cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(excel))) {
            assertThat(workbook.getSheet("員工彙總").getLastRowNum()).isGreaterThan(1);
            Set<String> codes = new HashSet<>();
            workbook.getSheet("代客預約明細").forEach(r -> codes.add(r.getCell(2).getStringCellValue()));
            assertThat(codes).contains(booked.getAppointmentCode());
            assertThat(workbook.getSheet("初體驗明細")).isNotNull();
        }
    }

    @Test
    void reportPagesRenderWithFirstVisits() throws Exception {
        Long order = walkIn(testData.dog(member).getName(), item(PerformanceCategory.BATH_SMALL));
        walkInPaymentService.checkout(order, PaymentMethod.CASH, staff.getUsername());

        assertThat(html(testData.admin(), "/admin/staff-kpi")).contains("現場單#" + order).contains("$900");
        assertThat(html(staff, "/admin/performance/my-kpi")).contains("現場單#" + order).contains("$900");
    }

    // ── 舊資料補登 ───────────────────────────────────────────────────────

    @Test
    void backfillRestoresOldRecordsFromOperationLogs() throws Exception {
        Appointment booked = paidWithoutKpi(testData.dog(member).getName());
        Appointment oldFormat = paidWithoutKpi(testData.dog(member).getName());
        Appointment self = paidWithoutKpi(testData.dog(member).getName());
        Appointment first = paidWithoutKpi(testData.dog(member).getName());
        log("APPOINTMENT", "STAFF_BOOK", "預約 " + code(booked), "代客建立・會員：測試");
        log("APPOINTMENT", "BOOK", "預約 " + code(oldFormat), "代客建立（測試）：毛孩");
        log("APPOINTMENT", "BOOK", "預約 " + code(self), "毛孩");
        log("CUSTOMER", "FIRST_VISIT_CONFIRMED", "毛孩 測試", "預約 #" + first.getId());

        runBackfill();
        runBackfill();

        assertThat(bookedBy(booked)).isEqualTo(staff.getId());
        assertThat(bookedBy(oldFormat)).isEqualTo(staff.getId());
        assertThat(bookedBy(self)).isNull();
        assertThat(appointmentRepository.findById(first.getId()).orElseThrow().getFirstVisit()).isTrue();
        assertThat(appointmentRepository.findById(booked.getId()).orElseThrow().getFirstVisit()).isNull();
    }

    @Test
    void backfillRestoresWhenStaffBookingsWereMade() throws Exception {
        Appointment logged = staffBookedWithoutTime();
        Appointment logGone = staffBookedWithoutTime();
        Appointment self = paidWithoutKpi(testData.dog(member).getName());
        log("APPOINTMENT", "STAFF_BOOK", "預約 " + code(logged), "代客建立・會員：測試");

        run("V29__backfill_appointment_booked_at.sql");
        run("V29__backfill_appointment_booked_at.sql");

        assertThat(bookedAt(logged)).isCloseTo(LocalDateTime.now(), within(5, ChronoUnit.MINUTES));
        assertThat(bookedAt(logGone)).isNotNull();
        assertThat(bookedAt(self)).isNull();
    }

    private Appointment staffBookedWithoutTime() {
        Appointment a = paidWithoutKpi(testData.dog(member).getName());
        a.setBookedByStaff(staff);
        a.setBookedAt(null);
        return appointmentRepository.save(a);
    }

    private LocalDateTime bookedAt(Appointment a) {
        return appointmentRepository.findById(a.getId()).orElseThrow().getBookedAt();
    }

    private void runBackfill() throws Exception {
        run("V28__backfill_staff_kpi.sql");
    }

    private void run(String migration) throws Exception {
        String sql = StreamUtils.copyToString(new ClassPathResource(
                "db/migration/" + migration).getInputStream(), StandardCharsets.UTF_8);
        String statements = sql.lines().filter(l -> !l.startsWith("--")).reduce("", (a, b) -> a + "\n" + b);
        for (String statement : statements.split(";")) {
            if (!statement.isBlank()) {
                jdbcTemplate.update(statement);
            }
        }
    }

    private void log(String category, String action, String target, String detail) {
        operationLogRepository.save(OperationLog.builder().actorUsername(staff.getUsername()).actorName(staff.getName())
                .category(category).action(action).targetDesc(target).detail(detail).createdAt(LocalDateTime.now()).build());
    }

    private Long bookedBy(Appointment a) {
        return transactionTemplate.execute(s -> {
            User by = appointmentRepository.findById(a.getId()).orElseThrow().getBookedByStaff();
            return by == null ? null : by.getId();
        });
    }

    private static String code(Appointment a) {
        return String.format("AP%03d", a.getId());
    }

    // ── 輔助方法 ─────────────────────────────────────────────────────────

    private String html(User user, String url) throws Exception {
        return mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, user))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static StaffKpiReport.StaffRow row(StaffKpiReport report, User user) {
        return report.staff().stream().filter(r -> user.getId().equals(r.staffId())).findFirst().orElseThrow();
    }

    private AppointmentResponse book(LocalDate day, LocalTime time, boolean staffAssisted) {
        return appointmentService.book(TestData.bookingRequest(testData.cat(member).getId(), day, time),
                member.getUsername(), staffAssisted, staff.getUsername());
    }

    private void setResult(Long id, boolean paid, AppointmentStatus status) {
        Appointment a = appointmentRepository.findById(id).orElseThrow();
        a.setPaid(paid);
        a.setStatus(status);
        appointmentRepository.save(a);
    }

    private Appointment appointment(String petName, String petType) {
        return appointmentRepository.save(Appointment.builder()
                .user(member).petName(petName).petType(petType)
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .totalAmount(0).paid(false).status(AppointmentStatus.IN_PROGRESS)
                .serviceEndedDone(true).finalCheckDone(true).build());
    }

    private Appointment paidWithoutKpi(String petName) {
        Appointment a = appointment(petName, "DOG");
        a.setPaid(true);
        a.setStatus(AppointmentStatus.COMPLETED);
        return appointmentRepository.save(a);
    }

    private void checkinItem(Appointment a, GroomingItem source, int price) {
        appointmentItemRepository.save(AppointmentItem.builder().appointment(a).groomingItemId(source.getId())
                .itemName(source.getName()).price(price).performanceCategory(source.getPerformanceCategory()).build());
        addToTotal(a, price);
    }

    private void retailItem(Appointment a, int price) {
        appointmentItemRepository.save(AppointmentItem.builder().appointment(a).retailProductId(product().getId())
                .itemName("加購商品").price(price).build());
        addToTotal(a, price);
    }

    private void addToTotal(Appointment a, int price) {
        a.setTotalAmount(a.getTotalAmount() + price);
        appointmentRepository.save(a);
    }

    private void pay(Appointment a) {
        CheckoutRequest req = new CheckoutRequest();
        req.setPaymentMethod(PaymentMethod.CASH);
        paymentService.checkout(a.getId(), req, staff.getUsername());
    }

    private Long walkIn(String petName, GroomingItem service) {
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(service.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName(petName);
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        Long id = walkInOrderService.create(req, staff.getUsername()).getId();
        WalkInOrder order = walkInOrderRepository.findById(id).orElseThrow();
        order.setServiceEndedDone(true);
        order.setFinalCheckDone(true);
        walkInOrderRepository.save(order);
        return id;
    }

    private Long retailOrder(String petName, RetailProduct product) {
        WalkInOrderCreateRequest.RetailItem line = new WalkInOrderCreateRequest.RetailItem();
        line.setRetailProductId(product.getId());
        line.setQuantity(1);
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName(petName);
        req.setItems(new ArrayList<>());
        req.setRetailItems(new ArrayList<>(List.of(line)));
        return walkInOrderService.create(req, staff.getUsername()).getId();
    }

    private RetailProduct product() {
        return retailProductRepository.save(RetailProduct.builder()
                .name("KPI測試商品" + UUID.randomUUID().toString().substring(0, 8))
                .price(800).unitCost(300).stockQuantity(50).build());
    }

    private GroomingItem item(PerformanceCategory category) {
        String code = "K" + UUID.randomUUID().toString().substring(0, 8);
        return groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("KPI測試項目" + code).price(1000.0).points(1.0)
                .performanceCategory(category).build());
    }
}
