package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.dto.MobileAppointmentCardView;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 員工頁面冒煙測試（網頁版代客預約、時段管理；手機版預約明細、現場單列表與開單）：
 * 頁面能正常渲染、畫面需要的資料都有、表單送出後導向正確。
 */
class StaffPagesSmokeTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private com.petgrooming.pet_system.service.AppointmentService appointmentService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void staffAssistedBookingPages() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        testData.dog(member);

        page(staff, get("/appointments/select-member"), "appointments/select-member");
        Map<String, Object> form = page(staff, get("/appointments/new").param("forUsername", member.getUsername()),
                "appointments/form");
        assertThat(form).containsEntry("forUsername", member.getUsername())
                .containsEntry("targetMemberName", member.getName())
                .containsKeys("myPets", "appointmentRequest", "groomingItems", "companySignatureImage");
        assertThat((List<?>) form.get("myPets")).hasSize(1);

        mvc.perform(as(staff, get("/appointments/new").param("forUsername", "nobody-" + UUID.randomUUID())))
                .andExpect(redirectedUrl("/appointments/select-member"));
        Map<String, Object> own = page(member, get("/appointments/new"), "appointments/form");
        assertThat(own.get("forUsername")).isNull();

        Map<String, Object> slots = page(staff, get("/appointments/slots").param("date", testData.openFutureDate().toString()),
                "appointments/slots");
        assertThat(slots).containsKey("slots");
    }

    @Test
    void slotManagementPagesAndClosedDates() throws Exception {
        User staff = testData.staff();
        // 要驗證「不是公休日」，必須挑開店日（固定公休星期會讓某些未來日期落在公休）
        LocalDate date = testData.openFutureDate();

        Map<String, Object> model = page(staff, get("/appointments/slots-manage").param("date", date.toString()),
                "appointments/slots-manage");
        assertThat(model).containsEntry("date", date).containsEntry("isClosedToday", false)
                .containsKeys("slots", "upcomingClosedDates", "weeklyClosureSetting", "templateSlots");

        mvc.perform(as(staff, post("/appointments/slots-manage/closed-date/add")
                        .param("date", date.toString()).param("reason", "員工旅遊")))
                .andExpect(redirectedUrl("/appointments/slots-manage?date=" + date))
                .andExpect(flash().attribute("successMsg", date + " 已設定為公休日"));
        assertThat(page(staff, get("/appointments/slots-manage").param("date", date.toString()), "appointments/slots-manage"))
                .containsEntry("isClosedToday", true);

        mvc.perform(as(staff, post("/appointments/slots-manage/closed-date/remove").param("date", date.toString())))
                .andExpect(redirectedUrl("/appointments/slots-manage?date=" + date))
                .andExpect(flash().attribute("successMsg", date + " 已取消公休設定"));
    }

    @Test
    void desktopDepositPageRecordsLastFiveDigits() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        LocalDate date = testData.openFutureDate();
        var booked = appointmentService.book(
                TestData.bookingRequest(testData.largeDog(customer).getId(), date, LocalTime.NOON),
                customer.getUsername());
        assertThat(booked.getStatus()).isEqualTo(AppointmentStatus.AWAITING_DEPOSIT);

        Map<String, Object> model = page(staff, get("/admin/deposits"), "admin/deposits");
        assertThat((List<?>) model.get("awaiting")).isNotEmpty();

        mvc.perform(as(staff, post("/admin/deposits/record")
                        .param("userId", customer.getId().toString()).param("date", date.toString())
                        .param("lastFiveDigits", "13579").param("note", "電話告知")))
                .andExpect(redirectedUrl("/admin/deposits"))
                .andExpect(flash().attributeExists("successMsg"));
        assertThat(appointmentRepository.findById(booked.getId()).orElseThrow().getStatus())
                .isEqualTo(AppointmentStatus.CONFIRMED);
    }

    @Test
    void catCheckinOrderCanOpenOtherAddons() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        var cat = testData.cat(customer);
        Appointment appointment = appointmentRepository.save(Appointment.builder()
                .user(customer).petName(cat.getName()).petType("CAT")
                .date(LocalDate.now()).startTime(LocalTime.of(11, 0)).endTime(LocalTime.of(13, 0))
                .totalAmount(1000).status(AppointmentStatus.CONFIRMED).build());

        String html = mvc.perform(as(staff, get("/appointments/" + appointment.getId() + "/checkin-order")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("id=\"otherItemsToggle\"").contains("id=\"otherItemsSection\"");
    }

    @Autowired private com.petgrooming.pet_system.service.WalletService walletService;

    @Test
    void adminCanEditMemberCardAndBalanceButStaffCannot() throws Exception {
        User admin = testData.admin();
        User staff = testData.staff();
        User customer = testData.customer();
        LocalDate expired = LocalDate.now().minusDays(1);

        mvc.perform(as(admin, post("/admin/customers/" + customer.getUsername() + "/card")
                        .param("tier", "GOLD").param("activatedAt", expired.minusYears(1).plusDays(1).toString())
                        .param("expiresAt", expired.toString()).param("reason", "匯入時到期日填錯")))
                .andExpect(redirectedUrl("/admin/customers/" + customer.getUsername()))
                .andExpect(flash().attributeExists("successMsg"));
        mvc.perform(as(admin, post("/admin/customers/" + customer.getUsername() + "/balance-adjust")
                        .param("direction", "add").param("amount", "300").param("reason", "補登")))
                .andExpect(flash().attributeExists("successMsg"));
        mvc.perform(as(staff, post("/admin/customers/" + customer.getUsername() + "/balance-adjust")
                .param("direction", "add").param("amount", "999").param("reason", "員工不能改")));

        assertThat(walletService.getWallet(customer.getUsername()).getBalance()).isEqualTo(300);
        String html = mvc.perform(as(admin, get("/admin/customers/" + customer.getUsername())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("金卡（已到期）").contains("/balance-adjust");
        String staffHtml = mvc.perform(as(staff, get("/admin/customers/" + customer.getUsername())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(staffHtml).contains("金卡（已到期）").doesNotContain("/balance-adjust");
    }

    @Test
    void mobileAppointmentDetail() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        Appointment appointment = appointmentRepository.save(Appointment.builder()
                .user(customer).petName("明細毛孩").petType("DOG")
                .date(LocalDate.now()).startTime(LocalTime.of(15, 30)).endTime(LocalTime.of(17, 30))
                .totalAmount(1000).paid(false).status(AppointmentStatus.PENDING_CONFIRM).build());

        Map<String, Object> model = page(staff, get("/m/appointments/" + appointment.getId()), "m/appointment-detail");

        MobileAppointmentCardView card = (MobileAppointmentCardView) model.get("card");
        assertThat(card.getId()).isEqualTo(appointment.getId());
        assertThat(card.getStage()).isEqualTo("confirm");
        assertThat(card.getStageLabel()).isEqualTo("待確認");
        assertThat(card.getState()).isEqualTo("pending");
        assertThat(card.getTime()).isEqualTo("15:30");
        assertThat(card.getPetInitial()).isEqualTo("明");
        assertThat(card.getSpecies()).isEqualTo("dog");
        assertThat(card.getSpeciesLabel()).isEqualTo("狗狗");
        assertThat(card.getDateLabel()).startsWith(LocalDate.now().getMonthValue() + "/" + LocalDate.now().getDayOfMonth() + " 週");
        assertThat(model).containsEntry("step", 0).containsEntry("canCheckout", false).containsEntry("canCancel", true); // 還沒核對不能結帳

        mvc.perform(as(staff, get("/m/appointments/999999999"))).andExpect(redirectedUrl("/m/appointments"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void mobileWalkInListSearchAndDetail() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        var dog = testData.dog(member);
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName(dog.getName());
        req.setItems(new ArrayList<>());
        req.setRetailItems(new ArrayList<>(List.of(retail())));
        Long orderId = walkInOrderService.create(req, staff.getUsername()).getId();

        Map<String, Object> list = page(staff, get("/m/walk-in"), "m/walk-in");
        assertThat((List<Map<String, Object>>) list.get("openOrders"))
                .anySatisfy(row -> assertThat(row.get("id")).isEqualTo(orderId));

        Map<String, Object> pick = page(staff, get("/m/walk-in/new").param("q", member.getName()), "m/walk-in-new");
        assertThat(pick).containsEntry("step", "pick").containsEntry("q", member.getName());
        assertThat((List<Map<String, Object>>) pick.get("results")).isNotEmpty();

        Map<String, Object> form = page(staff, get("/m/walk-in/new")
                .param("member", member.getUsername()).param("pet", dog.getName()), "m/walk-in-new");
        assertThat(form).containsEntry("step", "form").containsEntry("memberName", member.getName())
                .containsKeys("mainItems", "otherItems", "suggestedCode", "staffOptions", "retailProducts", "backQuery");

        Map<String, Object> detail = page(staff, get("/m/walk-in/" + orderId), "m/walk-in-detail");
        assertThat(detail).containsKeys("o", "row", "lines", "stage", "staffOptions").containsEntry("petSpecies", "dog");
        assertThat(((Map<String, Object>) detail.get("row")).get("id")).isEqualTo(orderId);
    }

    private WalkInOrderCreateRequest.RetailItem retail() {
        WalkInOrderCreateRequest.RetailItem item = new WalkInOrderCreateRequest.RetailItem();
        item.setRetailProductId(testRetailProductId());
        item.setQuantity(1);
        return item;
    }

    @Autowired private com.petgrooming.pet_system.service.RetailProductService retailProductService;

    private Long testRetailProductId() {
        return retailProductService.create("冒煙測試商品-" + UUID.randomUUID().toString().substring(0, 6), 100, 5, null, 50).getId();
    }

    @Test
    void petDatabaseShowsFullStaffMenu() throws Exception {
        User staff = testData.staff();
        String html = mvc.perform(as(staff, get("/admin/pet-database"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(html).contains("href=\"/admin/customers\" class=\"nav", "href=\"/admin/walk-in-orders\"",
                "href=\"/auth/switch-user\"");
    }

    @Test
    @SuppressWarnings("unchecked")
    void walletListShowsBalancePetsAndSearch() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        var dog = testData.dog(member);
        User noPet = testData.customer();
        walletService.adjustBalance(member.getUsername(), 1234, "測試");

        Map<String, Object> model = page(staff, get("/admin/wallets"), "admin/wallets");
        var wallets = (Map<String, com.petgrooming.pet_system.dto.WalletResponse>) model.get("walletsByUsername");
        var pets = (Map<String, List<String>>) model.get("petsByUsername");
        assertThat(wallets.get(member.getUsername()).getBalance()).isEqualTo(1234);
        assertThat(wallets.get(noPet.getUsername()).getBalance()).isZero();
        assertThat(pets.get(member.getUsername())).containsExactly(dog.getName());
        assertThat(pets.get(noPet.getUsername())).isEmpty();

        Map<String, Object> found = page(staff, get("/admin/wallets").param("keyword", dog.getName()), "admin/wallets");
        assertThat((List<User>) found.get("customers")).extracting(User::getUsername).contains(member.getUsername())
                .doesNotContain(noPet.getUsername());
    }

    private Map<String, Object> page(User user, MockHttpServletRequestBuilder request, String viewName) throws Exception {
        return mvc.perform(as(user, request))
                .andExpect(status().isOk())
                .andExpect(view().name(viewName))
                .andReturn().getModelAndView().getModel();
    }

    private MockHttpServletRequestBuilder as(User user, MockHttpServletRequestBuilder request) {
        return WebLogin.as(jwtUtils, user, request);
    }
}
