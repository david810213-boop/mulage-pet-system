package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.AppointmentDetailResponse.DetailItem;
import com.petgrooming.pet_system.dto.CheckoutRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.dto.WalkInOrderResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.DiscountRule;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.DiscountRuleRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 結束狗狗首次體驗優惠：狗照原價、貓照常；不影響已結帳的單的折扣標示。原本的暫停開關由 V107 轉成結束日期。 */
class DogFirstVisitPausedTest extends IntegrationTestBase {

    private static final LocalDate YESTERDAY = LocalDate.now().minusDays(1);

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private DiscountRuleService discountRuleService;
    @Autowired private DiscountRuleRepository discountRuleRepository;
    @Autowired private FirstVisitConfirmService firstVisitConfirmService;
    @Autowired private FirstVisitService firstVisitService;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private DataSource dataSource;
    @Autowired private PaymentService paymentService;
    @Autowired private AppointmentDetailService appointmentDetailService;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private WalkInPaymentService walkInPaymentService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private TestData testData;

    private MockMvc mvc;
    private User staff;
    private User owner;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        staff = testData.staff();
        owner = testData.customer();
    }

    @AfterEach
    void resumeOffer() {
        endDogOffer(null);
        firstVisitConfirmService.setRequired(false, "admin");
        jdbcTemplate.execute("DROP TABLE IF EXISTS dog_first_visit_discount_settings");
    }

    @Test
    void pausedDogPaysFullPriceWhileCatKeepsTheOffer() {
        endDogOffer(YESTERDAY);
        Appointment dog = appointment("DOG", PerformanceCategory.BATH_SMALL);
        Appointment cat = appointment("CAT", PerformanceCategory.BATH_CAT_S);

        assertThat(checkout(dog)).isEqualTo(1000);
        assertThat(checkout(cat)).isEqualTo(900);
        assertThat(types(dog)).containsExactly(DiscountType.NONE);
        assertThat(types(cat)).containsExactly(DiscountType.FIRST_VISIT);
        // 沒有折扣仍記為初體驗
        assertThat(appointmentRepository.findById(dog.getId()).orElseThrow().getFirstVisit()).isTrue();
    }

    @Test
    void refundedAppointmentFollowsTheCurrentSettingAgain() {
        Appointment a = appointment("DOG", PerformanceCategory.BATH_SMALL);
        assertThat(checkout(a)).isEqualTo(900);
        paymentService.refund(a.getId(), staff.getUsername());

        Appointment reopened = appointmentRepository.findById(a.getId()).orElseThrow();
        assertThat(reopened.getFirstVisit()).isNull();
    }

    @Test
    void walkInFollowsTheSwitch() {
        PetResponse dog = testData.dog(owner);
        endDogOffer(YESTERDAY);
        Long id = walkIn(dog.getName());

        WalkInOrderResponse result = walkInPaymentService.checkout(id, PaymentMethod.CASH, staff.getUsername());

        assertThat(result.getChargedAmount()).isEqualTo(1000);
        assertThat(result.getItems()).extracting(WalkInOrderResponse.ItemLine::getAppliedDiscountType)
                .containsExactly(DiscountType.NONE);
        assertThat(walkInOrderRepository.findById(id).orElseThrow().getFirstVisit()).isTrue();
    }

    @Test
    void customerPageHidesTheOfferForDogsOnly() throws Exception {
        endDogOffer(YESTERDAY);
        PetResponse dog = testData.dog(owner);
        PetResponse cat = testData.cat(owner);

        mvc.perform(get("/api/pets/" + dog.getId() + "/discount-status").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.specialDiscountLabel").value(nullValue()));
        mvc.perform(get("/api/pets/" + cat.getId() + "/discount-status").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.specialDiscountRate").value(0.9));
    }

    @Test
    void ordersServedBeforeTheOfferEndedKeepTheirLabel() {
        Appointment before = appointment("DOG", PerformanceCategory.BATH_SMALL);
        assertThat(checkout(before)).isEqualTo(900);
        endDogOffer(before.getDate());

        assertThat(types(before)).containsExactly(DiscountType.FIRST_VISIT);
    }

    /** 開關時期結帳的舊單：當時記下「暫停中」，就算服務日期在優惠期間內也不能標成有優惠。 */
    @Test
    void ordersPaidWhileSwitchedOffAreNotLabelled() {
        Appointment a = appointment("DOG", PerformanceCategory.BATH_SMALL);
        assertThat(checkout(a)).isEqualTo(900);
        Appointment stored = appointmentRepository.findById(a.getId()).orElseThrow();
        stored.setDogFirstVisitDiscount(false);
        appointmentRepository.save(stored);

        assertThat(types(a)).containsExactly(DiscountType.NONE);
    }

    /** 暫停時仍要問是不是第一次來店：初體驗統計與大型犬訂金都靠這個答案。 */
    @Test
    void stillAsksWhetherItIsTheFirstVisit() {
        firstVisitConfirmService.setRequired(true, "admin");
        PetResponse dog = testData.dog(owner);
        Long id = walkIn(dog.getName());
        assertThat(firstVisitService.questionForWalkIn(id).orElseThrow().firstVisitOffer()).isNotEmpty();

        endDogOffer(YESTERDAY);

        assertThat(discountRuleService.isPaused(DiscountType.FIRST_VISIT, PetType.DOG)).isTrue();
        assertThat(discountRuleService.isPaused(DiscountType.FIRST_VISIT, PetType.CAT)).isFalse();
        assertThat(firstVisitService.questionForWalkIn(id).orElseThrow().firstVisitOffer()).isEmpty();
    }

    @Test
    void migrationTurnsThePausedSwitchIntoAnEndDate() {
        runMigration();
        assertThat(dogOffer().getEndDate()).as("沒用過開關的店").isNull();

        jdbcTemplate.execute("CREATE TABLE dog_first_visit_discount_settings (id BIGINT AUTO_INCREMENT PRIMARY KEY, "
                + "enabled BIT(1) NOT NULL DEFAULT 1, updated_at DATETIME(6), updated_by VARCHAR(255))");
        jdbcTemplate.update("INSERT INTO dog_first_visit_discount_settings (enabled, updated_at) "
                + "VALUES (1, '2026-12-26 20:00:00')");
        runMigration();
        assertThat(dogOffer().getEndDate()).as("提供中").isNull();

        jdbcTemplate.update("UPDATE dog_first_visit_discount_settings SET enabled = 0");
        runMigration();
        assertThat(dogOffer().getEndDate()).as("暫停中").isEqualTo(LocalDate.of(2026, 12, 26));
        assertThat(discountRuleService.isPaused(DiscountType.FIRST_VISIT, PetType.CAT)).isFalse();
    }

    private void runMigration() {
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V107__carry_dog_first_visit_pause.sql"))
                .execute(dataSource);
    }

    private DiscountRule dogOffer() {
        return discountRuleRepository.findAll().stream()
                .filter(rule -> rule.getType() == DiscountType.FIRST_VISIT && rule.getPetType() == PetType.DOG)
                .findFirst().orElseThrow();
    }

    private void endDogOffer(LocalDate lastDay) {
        DiscountRule rule = dogOffer();
        rule.setEndDate(lastDay);
        discountRuleRepository.save(rule);
    }

    private String bearer() {
        return "Bearer " + jwtUtils.generateToken(owner.getUsername(), owner.getRole().name());
    }

    private int checkout(Appointment appointment) {
        CheckoutRequest req = new CheckoutRequest();
        req.setPaymentMethod(PaymentMethod.CASH);
        return paymentService.checkout(appointment.getId(), req, staff.getUsername()).getFinalAmount();
    }

    private List<DiscountType> types(Appointment appointment) {
        return transactionTemplate.execute(s -> appointmentDetailService
                .getAppointmentDetail(appointment.getId(), owner.getUsername()).getItems().stream()
                .map(DetailItem::getAppliedDiscountType).toList());
    }

    private Appointment appointment(String petType, PerformanceCategory category) {
        return appointmentRepository.save(Appointment.builder()
                .user(owner).petName("開關毛孩" + UUID.randomUUID().toString().substring(0, 6)).petType(petType)
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .selectedItems(new ArrayList<>(List.of(item(category))))
                .totalAmount(1000).paid(false).status(AppointmentStatus.IN_PROGRESS).finalCheckDone(true)
                .build());
    }

    private Long walkIn(String petName) {
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(item(PerformanceCategory.BATH_SMALL).getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(owner.getUsername());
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

    private GroomingItem item(PerformanceCategory category) {
        String code = "S" + UUID.randomUUID().toString().substring(0, 8);
        return groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("開關測試項目" + code).price(1000.0).points(1.0)
                .performanceCategory(category).build());
    }
}
