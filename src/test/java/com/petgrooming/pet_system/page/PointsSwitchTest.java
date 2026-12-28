package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.PendingOperatorMatrixResponse;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.StoreProfileRequest;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.dto.WalkInOrderResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.RetailSaleSource;
import com.petgrooming.pet_system.exception.InventoryException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.StoreProfile;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.OperationLogRepository;
import com.petgrooming.pet_system.repository.PerformanceRecordRepository;
import com.petgrooming.pet_system.repository.StoreProfileRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.service.AppointmentCheckInService;
import com.petgrooming.pet_system.service.PendingOperatorMatrixService;
import com.petgrooming.pet_system.service.RetailProductService;
import com.petgrooming.pet_system.service.RetailSalesService;
import com.petgrooming.pet_system.service.StoreProfileService;
import com.petgrooming.pet_system.service.WalkInOrderOperatorService;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 員工積分開關：既有店家照常使用；關閉時頁面找不到積分功能、也不記錄積分；再開啟只計算開啟之後的服務。 */
class PointsSwitchTest extends IntegrationTestBase {

    private static final String SETTINGS = "/admin/store-profile";
    private static final String[] POINTS_WORDS = {"積分", "績效", "獎金", "獎勵金", "待補經手人", "填經手人", "稍後補填"};

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private StoreProfileService storeProfileService;
    @Autowired private StoreProfileRepository storeProfileRepository;
    @Autowired private OperationLogRepository operationLogRepository;
    @Autowired private PerformanceRecordRepository performanceRecordRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private WalkInOrderOperatorService walkInOrderOperatorService;
    @Autowired private AppointmentCheckInService appointmentCheckInService;
    @Autowired private PendingOperatorMatrixService pendingOperatorMatrixService;
    @Autowired private RetailProductService retailProductService;
    @Autowired private RetailSalesService retailSalesService;

    private MockMvc mvc;
    private StoreProfileRequest original;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        original = storeProfileService.form();
    }

    /** 其他測試驗證的是既有店家的積分，開始使用的日期也要清掉。 */
    @AfterEach
    void restore() {
        StoreProfile profile = storeProfileRepository.findById(StoreProfile.SINGLE_ID).orElseThrow();
        profile.setPointsEnabled(null);
        profile.setPointsSince(null);
        profile.setLegacyStore(true);
        storeProfileRepository.save(profile);
        storeProfileService.update(original, "test");
    }

    @Test
    void existingStoreKeepsUsingPointsAndNewStoreDoesNot() throws Exception {
        assertThat(storeProfileService.current().isPointsEnabled()).isTrue();
        assertThat(storeProfileService.current().getPointsSince()).isNull();
        assertThat(new StoreProfile().usesPoints()).isFalse();

        User admin = testData.admin();
        assertThat(html(admin, "/admin")).contains("href=\"/admin/performance\"", "積分分類", "績效分類");
        assertThat(html(admin, "/admin/walk-in-orders")).contains("待補經手人（積分尚未計算）", "經手人積分結算");
        assertThat(html(admin, "/m/more")).contains("href=\"/m/operators\"", "我的績效");
        assertThat(html(admin, "/m/perf")).contains("待補");
    }

    @Test
    void switchedOffPagesShowNoPoints() throws Exception {
        User admin = testData.admin();
        User member = testData.customer();
        PetResponse dog = testData.dog(member);
        WalkInOrder order = saved(walkIn(admin, null, member, dog.getName()));
        order.setServiceEndedDone(true);
        walkInOrderRepository.save(order);
        Long arriving = appointment(member, dog.getName(), AppointmentStatus.CONFIRMED, false).getId();
        Long finished = appointment(member, dog.getName(), AppointmentStatus.IN_PROGRESS, true).getId();

        saveSetting(admin, false);

        for (String url : List.of("/dashboard", "/admin", "/admin/walk-in-orders",
                "/admin/walk-in-orders/" + order.getId() + "/final-check", "/appointments",
                "/appointments/" + arriving + "/checkin-order", "/appointments/" + finished + "/final-check",
                "/appointments/new?forUsername=" + member.getUsername(), "/admin/operation-logs?category=SUPPLY",
                "/admin/report", "/admin/retail-products", "/admin/member-import",
                "/admin/customers/" + member.getUsername(), "/payments",
                "/m/", "/m/more", "/m/walk-in", "/m/walk-in/" + order.getId(),
                "/m/walk-in/" + order.getId() + "/final-check",
                "/m/walk-in/new?member=" + member.getUsername() + "&pet=" + dog.getName(),
                "/m/appointments/" + arriving + "/checkin", "/m/appointments/" + finished + "/final-check")) {
            assertThat(visible(html(admin, url))).as(url).doesNotContain(POINTS_WORDS);
        }
        // 仍然可以記錄是誰做的
        assertThat(html(admin, "/m/walk-in/" + order.getId())).contains("選擇經手人");
    }

    @Test
    void switchedOffPagesAreClosed() throws Exception {
        User admin = testData.admin();
        saveSetting(admin, false);

        for (String url : List.of("/admin/performance", "/admin/performance/my", "/admin/performance/bonus-tiers",
                "/admin/performance/my-retail", "/admin/retail-report")) {
            mvc.perform(WebLogin.as(jwtUtils, admin, get(url))).andExpect(redirectedUrl("/dashboard"));
        }
        for (String url : List.of("/m/perf", "/m/operators")) {
            mvc.perform(WebLogin.as(jwtUtils, admin, get(url))).andExpect(redirectedUrl("/m/"));
        }
        mvc.perform(WebLogin.as(jwtUtils, admin, post("/m/operators"))).andExpect(redirectedUrl("/m/"));
    }

    @Test
    void switchedOffRecordsOperatorsButNoPoints() throws Exception {
        User admin = testData.admin();
        User operator = testData.staff();
        User member = testData.customer();
        saveSetting(admin, false);

        WalkInOrderResponse order = walkIn(admin, operator, member, testData.dog(member).getName());
        assertThat(order.getItems()).singleElement()
                .satisfies(item -> assertThat(item.getOperator()).isEqualTo(operator.getName()));
        assertThat(performanceRecordRepository.findByWalkInOrderId(order.getId())).isEmpty();

        Appointment appointment = appointment(member, "毛孩", AppointmentStatus.IN_PROGRESS, false);
        appointmentCheckInService.endService(appointment.getId(), operator.getUsername());
        assertThat(performanceRecordRepository.findByAppointmentId(appointment.getId())).isEmpty();
        assertThat(walkInOrderOperatorService.operatorPointsReport()).isEmpty();
    }

    /** 關閉後結帳頁沒有銷售美容師選單，不能因為沒選就擋下結帳。 */
    @Test
    void switchedOffCheckoutDoesNotAskForTheSeller() throws Exception {
        User admin = testData.admin();
        User member = testData.customer();
        Long orderId = walkIn(admin, null, member, testData.dog(member).getName()).getId();
        Long productId = retailProductService.create("開關測試商品" + UUID.randomUUID().toString().substring(0, 6),
                300, 5, null, 0, null, null).getId();
        walkInOrderService.addRetailItem(orderId, productId, 1, admin.getUsername());

        assertThatThrownBy(() -> retailSalesService.assignSellersAtCheckout(RetailSaleSource.WALK_IN, orderId, null, null))
                .isInstanceOf(InventoryException.class);
        saveSetting(admin, false);
        assertThatCode(() -> retailSalesService.assignSellersAtCheckout(RetailSaleSource.WALK_IN, orderId, null, null))
                .doesNotThrowAnyException();
    }

    /** 員工 KPI 是既有店家自己的規定：其他店就算使用積分，也沒有 KPI 頁面，結帳不必選銷售美容師。 */
    @Test
    void otherStoresUsePointsWithoutStaffKpi() throws Exception {
        User admin = testData.admin();
        User member = testData.customer();
        WalkInOrder order = saved(walkIn(admin, null, member, testData.dog(member).getName()));
        Long productId = retailProductService.create("別店測試商品" + UUID.randomUUID().toString().substring(0, 6),
                300, 5, null, 0, null, null).getId();
        walkInOrderService.addRetailItem(order.getId(), productId, 1, admin.getUsername());
        assertThat(html(admin, "/admin/retail-report")).contains("員工 KPI", "無人推薦");

        StoreProfile profile = storeProfileRepository.findById(StoreProfile.SINGLE_ID).orElseThrow();
        profile.setLegacyStore(false);
        storeProfileRepository.save(profile);
        saveSetting(admin, true);

        assertThat(html(admin, "/admin/retail-report")).contains("零售報表").doesNotContain("員工 KPI", "無人推薦");
        assertThat(html(admin, "/m/more")).contains("我的績效").doesNotContain("我的 KPI");
        assertThat(html(admin, "/admin/performance/my")).doesNotContain("我的 KPI");
        assertThat(html(admin, "/admin/walk-in-orders/" + order.getId() + "/checkout"))
                .contains("零售商品的銷售美容師", "沒選可以先結帳").doesNotContain("無人推薦");
        for (String url : List.of("/admin/staff-kpi", "/admin/staff-kpi/export.xlsx", "/admin/performance/my-kpi")) {
            mvc.perform(WebLogin.as(jwtUtils, admin, get(url))).andExpect(redirectedUrl("/dashboard"));
        }
        assertThatCode(() -> retailSalesService.assignSellersAtCheckout(RetailSaleSource.WALK_IN, order.getId(),
                List.of(productId), List.of(""))).doesNotThrowAnyException();
    }

    @Test
    void switchingBackOnCountsOnlyFromThatDay() throws Exception {
        User admin = testData.admin();
        User operator = testData.staff();
        User member = testData.customer();
        String petName = testData.dog(member).getName();
        saveSetting(admin, false);
        WalkInOrderResponse before = walkInYesterday(admin, null, member, petName);
        walkInYesterday(admin, operator, member, petName);

        saveSetting(admin, true);

        assertThat(storeProfileService.current().getPointsSince()).isEqualTo(LocalDate.now());
        assertThat(operationLogRepository.findAll()).anySatisfy(entry -> {
            assertThat(entry.getActorUsername()).isEqualTo(admin.getUsername());
            assertThat(entry.getDetail()).isEqualTo("員工積分與獎金：不使用 → 使用");
        });
        WalkInOrderResponse today = walkIn(admin, null, member, petName);
        assertThat(pendingOperatorMatrixService.buildWalkInMatrix()).extracting(PendingOperatorMatrixResponse::getCode)
                .contains("現場單#" + today.getId()).doesNotContain("現場單#" + before.getId());
        assertThat(walkInOrderOperatorService.operatorPointsReport())
                .noneMatch(row -> operator.getName().equals(row.getOperator()));

        walkInOrderOperatorService.fillOperator(before.getItems().get(0).getItemId(), operator.getId());
        walkInOrderOperatorService.fillOperator(today.getItems().get(0).getItemId(), operator.getId());
        assertThat(performanceRecordRepository.findByWalkInOrderId(before.getId())).isEmpty();
        assertThat(performanceRecordRepository.findByWalkInOrderId(today.getId()))
                .anySatisfy(r -> assertThat(r.getStaff().getId()).isEqualTo(operator.getId()));
    }

    private void saveSetting(User admin, boolean enabled) throws Exception {
        mvc.perform(WebLogin.as(jwtUtils, admin, post(SETTINGS))
                        .param("shortName", original.getShortName()).param("displayName", original.getDisplayName())
                        .param("legalName", original.getLegalName()).param("openingTime", "11:00")
                        .param("closingTime", "19:00").param("lastPickupTime", "19:30")
                        .param("pointsEnabled", String.valueOf(enabled)))
                .andExpect(redirectedUrl(SETTINGS)).andExpect(flash().attributeExists("successMsg"));
        assertThat(storeProfileService.current().isPointsEnabled()).isEqualTo(enabled);
        assertThat(html(admin, SETTINGS)).contains("<option value=\"" + enabled + "\" selected=\"selected\">");
    }

    private String html(User user, String url) throws Exception {
        return mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, user))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** 去掉 HTML 註解與程式裡整行的註解，剩下的才是使用者可能看到的文字。 */
    private static String visible(String html) {
        return html.replaceAll("(?s)<!--.*?-->", "").replaceAll("(?m)^\\s*//.*$", "");
    }

    private Appointment appointment(User customer, String petName, AppointmentStatus status, boolean ended) {
        return appointmentRepository.save(Appointment.builder()
                .user(customer).petName(petName).petType("DOG").date(LocalDate.now())
                .startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0)).totalAmount(0).paid(false)
                .status(status).serviceEndedDone(ended).finalCheckDone(false).build());
    }

    private WalkInOrder saved(WalkInOrderResponse created) {
        return walkInOrderRepository.findById(created.getId()).orElseThrow();
    }

    private WalkInOrderResponse walkInYesterday(User creator, User operator, User member, String petName) {
        WalkInOrderResponse created = walkIn(creator, operator, member, petName);
        WalkInOrder order = saved(created);
        order.setCreatedAt(LocalDateTime.now().minusDays(1));
        walkInOrderRepository.save(order);
        return created;
    }

    private WalkInOrderResponse walkIn(User creator, User operator, User member, String petName) {
        String code = "P" + UUID.randomUUID().toString().substring(0, 8);
        groomingItemRepository.save(GroomingItem.builder().itemCode(code).name("開關測試項目" + code).price(800.0)
                .points(3.0).performanceCategory(PerformanceCategory.BATH_SMALL).discountEligible(true).build());
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(code);
        line.setOperatorStaffId(operator == null ? null : operator.getId());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName(petName);
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        return walkInOrderService.create(req, creator.getUsername());
    }
}
