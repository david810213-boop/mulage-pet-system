package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.AppointmentDetailResponse.DetailItem;
import com.petgrooming.pet_system.dto.CheckoutRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.dto.WalkInOrderResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.DiscountType;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.DogFirstVisitDiscountSettingRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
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

/** 暫停狗狗首次體驗 9 折：狗照原價、貓照常；切換不影響已結帳的單的折扣標示。 */
class DogFirstVisitDiscountSwitchTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private DogFirstVisitDiscountSwitch discountSwitch;
    @Autowired private DogFirstVisitDiscountSettingRepository settingRepository;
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
    void resetSetting() {
        settingRepository.deleteAll();
    }

    @Test
    void pausedDogPaysFullPriceWhileCatKeepsTheOffer() {
        discountSwitch.setEnabled(false, "admin");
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
    void paidOrdersKeepTheLabelTheyHadAtCheckout() {
        Appointment before = appointment("DOG", PerformanceCategory.BATH_SMALL);
        assertThat(checkout(before)).isEqualTo(900);
        discountSwitch.setEnabled(false, "admin");
        Appointment paused = appointment("DOG", PerformanceCategory.BATH_SMALL);
        assertThat(checkout(paused)).isEqualTo(1000);

        assertThat(types(before)).containsExactly(DiscountType.FIRST_VISIT);
        discountSwitch.setEnabled(true, "admin");
        assertThat(types(paused)).containsExactly(DiscountType.NONE);
    }

    @Test
    void ordersPaidBeforeThisSettingExistedAreStillLabelledAsDiscounted() {
        Appointment old = appointment("DOG", PerformanceCategory.BATH_SMALL);
        checkout(old);
        Appointment stored = appointmentRepository.findById(old.getId()).orElseThrow();
        stored.setDogFirstVisitDiscount(null);
        appointmentRepository.save(stored);
        discountSwitch.setEnabled(false, "admin");

        assertThat(types(old)).containsExactly(DiscountType.FIRST_VISIT);
    }

    @Test
    void refundedAppointmentFollowsTheCurrentSettingAgain() {
        Appointment a = appointment("DOG", PerformanceCategory.BATH_SMALL);
        assertThat(checkout(a)).isEqualTo(900);
        paymentService.refund(a.getId(), staff.getUsername());

        Appointment reopened = appointmentRepository.findById(a.getId()).orElseThrow();
        assertThat(reopened.getFirstVisit()).isNull();
        assertThat(reopened.getDogFirstVisitDiscount()).isNull();
    }

    @Test
    void walkInFollowsTheSwitch() {
        PetResponse dog = testData.dog(owner);
        discountSwitch.setEnabled(false, "admin");
        Long id = walkIn(dog.getName());

        WalkInOrderResponse result = walkInPaymentService.checkout(id, PaymentMethod.CASH, staff.getUsername());

        assertThat(result.getChargedAmount()).isEqualTo(1000);
        assertThat(result.getItems()).extracting(WalkInOrderResponse.ItemLine::getAppliedDiscountType)
                .containsExactly(DiscountType.NONE);
        assertThat(walkInOrderRepository.findById(id).orElseThrow().getFirstVisit()).isTrue();
    }

    @Test
    void customerPageHidesTheOfferForDogsOnly() throws Exception {
        discountSwitch.setEnabled(false, "admin");
        PetResponse dog = testData.dog(owner);
        PetResponse cat = testData.cat(owner);

        mvc.perform(get("/api/pets/" + dog.getId() + "/discount-status").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstVisitEligible").value(false))
                .andExpect(jsonPath("$.specialDiscountLabel").value(nullValue()));
        mvc.perform(get("/api/pets/" + cat.getId() + "/discount-status").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.specialDiscountRate").value(0.9));
    }

    @Test
    void onlyAdminCanSwitch() throws Exception {
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/dog-first-visit-discount")).param("enabled", "false"));
        assertThat(discountSwitch.isEnabled()).isTrue();

        User admin = testData.admin();
        mvc.perform(WebLogin.as(jwtUtils, admin, post("/admin/dog-first-visit-discount")).param("enabled", "false"))
                .andExpect(redirectedUrl("/admin#dog-first-visit"));
        assertThat(discountSwitch.isEnabled()).isFalse();
        mvc.perform(get("/admin").cookie(WebLogin.cookie(jwtUtils, admin))).andExpect(status().isOk())
                .andExpect(content().string(containsString("恢復狗狗 9 折")));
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
