package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.dto.AppointmentAdminResponse;
import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.service.DashboardService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.utils.JwtUtils;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 預約列表（網頁版、手機版）：篩選條件、統計數字（今日營收與首頁一致，以實收金額計）、手機版分組與日期列。
 * 資料庫是共用的，統計數字以「加入已知資料前後的差額」驗證，清單以這次建立的唯一日期／名字篩選。
 */
class AppointmentListPageTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private DashboardService dashboardService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void staffListFiltersByDateStatusPaidAndKeyword() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        LocalDate date = TestData.uniqueFutureDate();
        String tag = tag();
        Appointment confirmed = appointment(customer, date, AppointmentStatus.CONFIRMED, false, tag + "甲");
        Appointment paid = appointment(customer, date, AppointmentStatus.IN_PROGRESS, true, tag + "乙");
        Appointment cancelled = appointment(customer, date, AppointmentStatus.CANCELLED, false, tag + "丙");

        assertThat(adminIds(webList(staff, "dateFrom", date, "dateTo", date)))
                .containsExactlyInAnyOrder(confirmed.getId(), paid.getId(), cancelled.getId());
        assertThat(adminIds(webList(staff, "dateFrom", date, "dateTo", date, "status", "IN_PROGRESS")))
                .containsExactly(paid.getId());
        assertThat(adminIds(webList(staff, "dateFrom", date, "dateTo", date, "paidStatus", "PAID")))
                .containsExactly(paid.getId());
        assertThat(adminIds(webList(staff, "dateFrom", date, "dateTo", date, "paidStatus", "UNPAID")))
                .containsExactlyInAnyOrder(confirmed.getId(), cancelled.getId());
        assertThat(adminIds(webList(staff, "keyword", " " + tag.toUpperCase() + "乙 ")))
                .containsExactly(paid.getId());
        assertThat(adminIds(webList(staff, "keyword", String.valueOf(confirmed.getId()))))
                .contains(confirmed.getId());
    }

    @Test
    void staffListShowsDateShortcutsThatKeepStatus() throws Exception {
        java.time.LocalDate today = java.time.LocalDate.now();
        String html = mvc.perform(get("/appointments")
                        .param("dateFrom", today.toString()).param("dateTo", today.toString())
                        .param("status", "CONFIRMED")
                        .cookie(new Cookie("JWT_TOKEN", jwtUtils.generateToken(
                                testData.staff().getUsername(), testData.staff().getRole().name()))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String todayLink = "/appointments?dateFrom=" + today + "&amp;dateTo=" + today + "&amp;status=CONFIRMED";
        String tomorrowLink = "/appointments?dateFrom=" + today.plusDays(1) + "&amp;dateTo=" + today.plusDays(1)
                + "&amp;status=CONFIRMED";
        assertThat(html).contains(todayLink).contains(tomorrowLink)
                .contains("/appointments?status=CONFIRMED&amp;dateFrom=" + today + "&amp;dateTo=" + today)
                .contains("今天（");
    }

    @Test
    void staffSummaryCountsTodayAndPending() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        Map<String, Object> before = webList(staff);

        LocalDate today = LocalDate.now();
        appointment(customer, today, AppointmentStatus.CONFIRMED, false, tag());
        appointment(customer, today, AppointmentStatus.COMPLETED, false, tag());
        appointment(customer, today, AppointmentStatus.CANCELLED, false, tag());
        appointment(customer, today.plusDays(3), AppointmentStatus.PENDING_CONFIRM, false, tag());

        Map<String, Object> after = webList(staff);
        assertThat(delta(before, after, "todayCount")).isEqualTo(2);
        assertThat(delta(before, after, "completedCount")).isEqualTo(1);
        assertThat(delta(before, after, "pendingCount")).isEqualTo(1);
        assertThat(after.get("today")).isEqualTo(today);
    }

    @Test
    void todayRevenueIsTheChargedAmountSameAsTheDashboard() throws Exception {
        User staff = testData.staff();
        Map<String, Object> before = webList(staff);

        walkInOrderRepository.save(WalkInOrder.builder()
                .petName("營收毛孩").totalAmount(500).chargedAmount(450).createdBy("列表測試")
                .paid(true).paymentMethod(PaymentMethod.CASH).paymentTime(LocalDateTime.now()).build());

        Map<String, Object> after = webList(staff);
        assertThat(delta(before, after, "todayRevenue")).isEqualTo(450);
        assertThat(after.get("todayRevenue")).isEqualTo(dashboardService.todayRevenue(LocalDate.now()));
    }

    @Test
    void customerSeesOnlyOwnAppointmentsWithFilters() throws Exception {
        User customer = testData.customer();
        LocalDate date = TestData.uniqueFutureDate();
        Appointment mine = appointment(customer, date, AppointmentStatus.CONFIRMED, false, tag());
        Appointment minePaid = appointment(customer, date, AppointmentStatus.COMPLETED, true, tag());
        appointment(testData.customer(), date, AppointmentStatus.CONFIRMED, false, tag());

        Map<String, Object> model = webList(customer, "dateFrom", date, "dateTo", date);
        assertThat(customerIds(model)).containsExactlyInAnyOrder(mine.getId(), minePaid.getId());
        assertThat(model).doesNotContainKey("todayCount");
        assertThat(customerIds(webList(customer, "paidStatus", "PAID"))).containsExactly(minePaid.getId());
        assertThat(customerIds(webList(customer, "keyword", minePaid.getPetName()))).containsExactly(minePaid.getId());
        assertThat(customerIds(webList(customer, "status", "CONFIRMED"))).containsExactly(mine.getId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void mobileListPicksByDateKeywordAndFilter() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        LocalDate date = TestData.uniqueFutureDate();
        String tag = tag();
        Appointment late = appointment(customer, date, AppointmentStatus.CONFIRMED, false, tag + "晚", LocalTime.of(15, 0));
        Appointment early = appointment(customer, date, AppointmentStatus.PENDING_CONFIRM, false, tag + "早", LocalTime.of(10, 0));
        Appointment cancelled = appointment(customer, date, AppointmentStatus.CANCELLED, false, tag + "消");

        Map<String, Object> byDate = mobileList(staff, "date", date.toString(), "f", "pending");
        assertThat(byDate.get("total")).isEqualTo(3);
        assertThat(byDate.get("f")).isEqualTo("");
        assertThat(byDate.get("selectedDate")).isEqualTo(date);
        Map<String, List<?>> groups = (Map<String, List<?>>) byDate.get("groups");
        assertThat(groups).hasSize(1);
        assertThat(groups.values().iterator().next()).hasSize(3);

        Map<String, Object> byKeyword = mobileList(staff, "q", "  " + tag + "早 ");
        assertThat(byKeyword.get("total")).isEqualTo(1);
        assertThat(byKeyword.get("q")).isEqualTo(tag + "早");

        Map<String, Object> pending = mobileList(staff, "f", "pending");
        assertThat(pending.get("f")).isEqualTo("pending");
        assertThat(cardIds(pending)).contains(early.getId()).doesNotContain(late.getId(), cancelled.getId());
        assertThat(cardIds(mobileList(staff, "f", "cancelled"))).doesNotContain(late.getId(), early.getId());

        Map<String, Object> upcoming = mobileList(staff);
        assertThat(upcoming.get("f")).isEqualTo("upcoming");
        List<Map<String, Object>> days = (List<Map<String, Object>>) upcoming.get("days");
        assertThat(days).hasSize(7);
        assertThat(days.get(0)).containsEntry("week", "今天").containsEntry("iso", LocalDate.now().toString())
                .containsEntry("on", false);
        assertThat(upcoming).containsKeys("pendingCount", "servingCount");
    }

    @Test
    void staffListIsPagedInDatabase() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        LocalDate date = TestData.uniqueFutureDate();
        String tag = tag();
        List<Long> created = new java.util.ArrayList<>();
        int total = com.petgrooming.pet_system.service.AppointmentListService.STAFF_PAGE_SIZE + 5;
        for (int i = 0; i < total; i++) {
            created.add(appointment(customer, date, AppointmentStatus.CONFIRMED, false, tag + "-" + i).getId());
        }
        // 同一天同一時段：依建立順序
        int size = com.petgrooming.pet_system.service.AppointmentListService.STAFF_PAGE_SIZE;

        Map<String, Object> first = webList(staff, "keyword", tag, "range", "all");
        assertThat(adminIds(first)).containsExactlyElementsOf(created.subList(0, size));
        assertThat(first).containsEntry("page", 1).containsEntry("totalPages", 2).containsEntry("totalCount", (long) total);

        Map<String, Object> second = webList(staff, "keyword", tag, "range", "all", "page", 2);
        assertThat(adminIds(second)).containsExactlyElementsOf(created.subList(size, total));
        assertThat(second).containsEntry("page", 2);

        String html = mvc.perform(get("/appointments").param("keyword", tag).param("range", "all")
                        .cookie(new Cookie("JWT_TOKEN", jwtUtils.generateToken(staff.getUsername(), staff.getRole().name()))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("第 1 / 2 頁（共 " + total + " 筆）").contains("page=2");
    }

    @Test
    void listIsGroupedByDayWithTodayAndUpcomingFirst() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        LocalDate today = LocalDate.now();
        String tag = tag();
        Appointment past2 = appointment(customer, today.minusDays(2), AppointmentStatus.COMPLETED, true, tag + "前",
                LocalTime.of(10, 0));
        Appointment past1 = appointment(customer, today.minusDays(1), AppointmentStatus.COMPLETED, true, tag + "昨",
                LocalTime.of(10, 0));
        Appointment todayLate = appointment(customer, today, AppointmentStatus.CONFIRMED, false, tag + "晚",
                LocalTime.of(15, 0));
        Appointment todayEarly = appointment(customer, today, AppointmentStatus.CONFIRMED, false, tag + "早",
                LocalTime.of(10, 0));
        Appointment future = appointment(customer, today.plusDays(3), AppointmentStatus.CONFIRMED, false, tag + "後",
                LocalTime.of(9, 0));
        List<Long> expected = List.of(todayEarly.getId(), todayLate.getId(), future.getId(), past1.getId(), past2.getId());

        assertThat(adminIds(webList(staff, "keyword", tag, "range", "all"))).containsExactlyElementsOf(expected);
        assertThat(customerIds(webList(customer, "keyword", tag))).containsExactlyElementsOf(expected);

        String html = mvc.perform(get("/appointments").param("keyword", tag).param("range", "all")
                        .cookie(new Cookie("JWT_TOKEN", jwtUtils.generateToken(staff.getUsername(), staff.getRole().name()))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        // 四個日期各一個標題，今天有兩筆
        assertThat(html.split("class=\"day-row\"", -1)).hasSize(5);
        assertThat(html).contains("class=\"day-tag\"").contains("2 筆")
                .contains("15:00").contains(tag + "晚");
    }

    @Test
    void mobileTabsFollowDatesAndStatus() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        LocalDate today = LocalDate.now();
        String tag = tag();
        // 排在「過去 60 天」最前面（前一天的最晚時段），共用資料庫裡其他測試的歷史預約再多也看得到
        Appointment recent = appointment(customer, today.minusDays(1), AppointmentStatus.COMPLETED, true, tag + "近",
                LocalTime.of(18, 30));
        Appointment old = appointment(customer, today.minusDays(90), AppointmentStatus.COMPLETED, true, tag + "舊");
        Appointment serving = appointment(customer, today.minusDays(1), AppointmentStatus.IN_PROGRESS, false, tag + "中",
                LocalTime.of(18, 0));
        Appointment upcoming = appointment(customer, today.plusDays(1), AppointmentStatus.CONFIRMED, false, tag + "後");

        assertThat(cardIds(mobileList(staff, "f", "past"))).contains(recent.getId(), serving.getId())
                .doesNotContain(old.getId(), upcoming.getId());
        assertThat(cardIds(mobileList(staff, "f", "serving"))).contains(serving.getId())
                .doesNotContain(recent.getId(), upcoming.getId());
        assertThat(cardIds(mobileList(staff))).contains(upcoming.getId())
                .doesNotContain(recent.getId(), old.getId(), serving.getId());
        assertThat(cardIds(mobileList(staff, "q", "AP" + String.format("%03d", old.getId())))).containsExactly(old.getId());
    }

    @SuppressWarnings("unchecked")
    private static List<Long> cardIds(Map<String, Object> model) {
        return ((Map<String, List<Object>>) model.get("groups")).values().stream()
                .flatMap(List::stream)
                .map(card -> {
                    try {
                        return (Long) card.getClass().getMethod("getId").invoke(card);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                })
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Long> adminIds(Map<String, Object> model) {
        return ((List<AppointmentAdminResponse>) model.get("appointments")).stream()
                .map(AppointmentAdminResponse::getId).toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Long> customerIds(Map<String, Object> model) {
        return ((List<AppointmentResponse>) model.get("appointments")).stream()
                .map(AppointmentResponse::getId).toList();
    }

    private Map<String, Object> webList(User user, Object... params) throws Exception {
        return page(user, "/appointments", params);
    }

    private Map<String, Object> mobileList(User user, Object... params) throws Exception {
        return page(user, "/m/appointments", params);
    }

    private Map<String, Object> page(User user, String path, Object... params) throws Exception {
        var request = get(path).cookie(new Cookie("JWT_TOKEN",
                jwtUtils.generateToken(user.getUsername(), user.getRole().name())));
        for (int i = 0; i < params.length; i += 2) {
            request.param((String) params[i], params[i + 1].toString());
        }
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getModelAndView().getModel();
    }

    private static long delta(Map<String, Object> before, Map<String, Object> after, String key) {
        return ((Number) after.get(key)).longValue() - ((Number) before.get(key)).longValue();
    }

    private static String tag() {
        return "列表" + UUID.randomUUID().toString().substring(0, 6);
    }

    private Appointment appointment(User customer, LocalDate date, AppointmentStatus status, boolean paid, String petName) {
        return appointment(customer, date, status, paid, petName, LocalTime.NOON);
    }

    private Appointment appointment(User customer, LocalDate date, AppointmentStatus status, boolean paid, String petName,
                                    LocalTime start) {
        return appointmentRepository.save(Appointment.builder()
                .user(customer).petName(petName).petType("CAT")
                .date(date).startTime(start).endTime(start.plusHours(2))
                .totalAmount(1000).paid(paid).status(status)
                .build());
    }
}
