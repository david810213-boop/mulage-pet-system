package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.FinalCheckDraft;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.FinalCheckDraftRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 核對頁「先保存」與洗劑配方：核對頁要給家長簽名，配方放在右上角鎖頭打開的「員工備忘」抽屜
 * （沒按儲存就不送這個欄位）；四個結帳頁也能填，存在預約／現場單；先保存的核對單帶回頁面、
 * 完成核對後刪除；配方只有員工看得到。
 */
class FinalCheckDraftAndShampooTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private AppointmentItemRepository appointmentItemRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private FinalCheckDraftRepository draftRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private WalkInOrderService walkInOrderService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void formulaIsFilledInFinalCheckMemoOrAtCheckout() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        PetResponse dog = testData.dog(customer);
        Appointment previous = appointment(customer, dog.getName());
        previous.setShampooFormula("燕麥洗劑 1:5");
        appointmentRepository.save(previous);
        Appointment current = appointment(customer, dog.getName());

        // 核對頁：右上角鎖頭打開員工備忘，裡面有歷次配方可沿用；隱藏欄位預設停用，沒按儲存就不送
        assertThat(html(staff, "/appointments/" + current.getId() + "/final-check"))
                .contains("id=\"shampooMemoOpen\"").contains("data-memo-value disabled")
                .contains("form=\"finalCheckForm\"").contains("燕麥洗劑 1:5").contains("保存核對單");
        assertThat(html(staff, "/m/appointments/" + current.getId() + "/final-check"))
                .contains("id=\"shampooMemoOpen\"").contains("form=\"checkForm\"").contains("燕麥洗劑 1:5");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/appointments/" + current.getId() + "/final-check/draft"))
                        .param("note", "耳朵乾淨"))
                .andExpect(status().is3xxRedirection());
        assertThat(html(staff, "/appointments/" + current.getId() + "/final-check")).contains("耳朵乾淨");
        assertThat(html(staff, "/m/appointments/" + current.getId())).contains("核對單已保存");

        // 在員工備忘填了配方再送出核對：存到預約上
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/appointments/" + current.getId() + "/final-check"))
                        .param("note", "耳朵乾淨")
                        .param("shampooFormula", "燕麥洗劑 1:5＋護毛素")
                        .param("signatureData", TestData.SIGNATURE))
                .andExpect(status().is3xxRedirection());
        assertThat(draftRepository.findByOrderTypeAndOrderId(FinalCheckDraft.APPOINTMENT, current.getId())).isEmpty();
        assertThat(appointmentRepository.findById(current.getId()).orElseThrow().getShampooFormula())
                .isEqualTo("燕麥洗劑 1:5＋護毛素");

        // 結帳頁帶出核對時填的配方，也有上次的配方與「沿用上次」，網頁版、手機版都有
        assertThat(html(staff, "/payments/checkout/" + current.getId()))
                .contains("洗劑配方").contains("燕麥洗劑 1:5＋護毛素").contains("沿用上次");
        assertThat(html(staff, "/m/appointments/" + current.getId() + "/checkout"))
                .contains("洗劑配方").contains("燕麥洗劑 1:5").contains("沿用上次");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/payments/checkout/" + current.getId() + "/submit"))
                        .param("paymentMethod", "CASH")
                        .param("shampooFormula", "  燕麥洗劑 1:4＋護毛素  "))
                .andExpect(status().is3xxRedirection());

        Appointment done = appointmentRepository.findById(current.getId()).orElseThrow();
        assertThat(done.isPaid()).isTrue();
        assertThat(done.getShampooFormula()).isEqualTo("燕麥洗劑 1:4＋護毛素");
        assertThat(html(staff, "/admin/customers/" + customer.getUsername()))
                .contains("歷次洗劑配方").contains("燕麥洗劑 1:4＋護毛素").contains("燕麥洗劑 1:5");
    }

    /** 這次改版前「先保存」核對單裡已經填的配方，核對送出後搬到預約上，結帳頁帶出來。 */
    @Test
    void formulaSavedInOldDraftMovesToTheAppointment() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        PetResponse dog = testData.dog(customer);
        Appointment current = appointment(customer, dog.getName());

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/appointments/" + current.getId() + "/final-check/draft"))
                        .param("note", "毛有點打結")
                        .param("shampooFormula", "低敏洗劑"))
                .andExpect(status().is3xxRedirection());
        // 再保存一次、沒在員工備忘按儲存（不送配方欄位）不會把配方清掉
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/appointments/" + current.getId() + "/final-check/draft"))
                        .param("note", "毛有點打結，已梳開"))
                .andExpect(redirectedUrl("/m/"));

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/appointments/" + current.getId() + "/final-check"))
                        .param("note", "毛有點打結，已梳開")
                        .param("signatureData", TestData.SIGNATURE))
                .andExpect(status().is3xxRedirection());

        assertThat(appointmentRepository.findById(current.getId()).orElseThrow().getShampooFormula()).isEqualTo("低敏洗劑");
        assertThat(html(staff, "/m/appointments/" + current.getId() + "/checkout")).contains("低敏洗劑");
    }

    @Test
    void walkInCheckoutSavesFormula() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        WalkInOrder order = walkIn(staff, member);
        order.setFinalCheckDone(true);
        walkInOrderRepository.save(order);

        assertThat(html(staff, "/admin/walk-in-orders/" + order.getId() + "/checkout")).contains("洗劑配方");
        assertThat(html(staff, "/m/walk-in/" + order.getId() + "/checkout")).contains("洗劑配方");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/walk-in/" + order.getId() + "/checkout"))
                        .param("paymentMethod", "CASH")
                        .param("shampooFormula", "除蚤洗劑 1:3"))
                .andExpect(status().is3xxRedirection());

        WalkInOrder paid = walkInOrderRepository.findById(order.getId()).orElseThrow();
        assertThat(paid.isPaid()).isTrue();
        assertThat(paid.getShampooFormula()).isEqualTo("除蚤洗劑 1:3");
    }

    @Test
    void draftRequiresSomething() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        PetResponse dog = testData.dog(customer);
        Appointment current = appointment(customer, dog.getName());

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/appointments/" + current.getId() + "/final-check/draft"))
                        .param("note", " "))
                .andExpect(status().is3xxRedirection());

        assertThat(draftRepository.findByOrderTypeAndOrderId(FinalCheckDraft.APPOINTMENT, current.getId())).isEmpty();
    }

    /** 有做調理的預約單：沒填員工備忘不能先保存、也不能送出核對，填過一次之後就不用再填。 */
    @Test
    void appointmentWithCareItemNeedsFormula() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        for (String prefix : List.of("/appointments/", "/m/appointments/")) {
            Appointment a = appointment(customer, testData.dog(customer).getName());
            String url = prefix + a.getId() + "/final-check";
            assertThat(html(staff, url)).contains("data-required=\"false\"");
            appointmentItemRepository.save(AppointmentItem.builder().appointment(a)
                    .itemName("小型犬-短毛-基礎定制調理（加購）").price(300)
                    .performanceCategory(PerformanceCategory.OTHER).build());
            assertThat(html(staff, url)).contains("data-required=\"true\"");

            mvc.perform(WebLogin.as(jwtUtils, staff, post(url + "/draft")).param("note", "耳朵乾淨"));
            mvc.perform(WebLogin.as(jwtUtils, staff, post(url + "/draft")).param("note", "耳朵乾淨")
                    .param("shampooFormula", "  "));
            assertThat(draftRepository.findByOrderTypeAndOrderId(FinalCheckDraft.APPOINTMENT, a.getId())).isEmpty();
            mvc.perform(WebLogin.as(jwtUtils, staff, post(url)).param("note", "耳朵乾淨")
                    .param("signatureData", TestData.SIGNATURE));
            assertThat(appointmentRepository.findById(a.getId()).orElseThrow().isFinalCheckDone()).isFalse();

            mvc.perform(WebLogin.as(jwtUtils, staff, post(url + "/draft")).param("note", "耳朵乾淨")
                    .param("shampooFormula", "燕麥 1:5"));
            assertThat(draftRepository.findByOrderTypeAndOrderId(FinalCheckDraft.APPOINTMENT, a.getId())).isPresent();
            mvc.perform(WebLogin.as(jwtUtils, staff, post(url)).param("note", "耳朵乾淨")
                    .param("signatureData", TestData.SIGNATURE));
            Appointment done = appointmentRepository.findById(a.getId()).orElseThrow();
            assertThat(done.isFinalCheckDone()).isTrue();
            assertThat(done.getShampooFormula()).isEqualTo("燕麥 1:5");
        }
    }

    @Test
    void walkInWithCareItemNeedsFormula() throws Exception {
        User staff = testData.staff();
        for (String prefix : List.of("/admin/walk-in-orders/", "/m/walk-in/")) {
            WalkInOrder order = walkIn(staff, testData.customer());
            order.getItems().get(0).setPerformanceCategory(PerformanceCategory.HC);
            walkInOrderRepository.save(order);
            String url = prefix + order.getId() + "/final-check";
            assertThat(html(staff, url)).contains("data-required=\"true\"");

            mvc.perform(WebLogin.as(jwtUtils, staff, post(url + "/draft")).param("note", "指甲已修短"));
            assertThat(draftRepository.findByOrderTypeAndOrderId(FinalCheckDraft.WALK_IN, order.getId())).isEmpty();
            mvc.perform(WebLogin.as(jwtUtils, staff, post(url)).param("note", "指甲已修短")
                    .param("signatureData", TestData.SIGNATURE));
            assertThat(walkInOrderRepository.findById(order.getId()).orElseThrow().isFinalCheckDone()).isFalse();

            mvc.perform(WebLogin.as(jwtUtils, staff, post(url)).param("note", "指甲已修短")
                    .param("shampooFormula", "護毛 1:10").param("signatureData", TestData.SIGNATURE));
            assertThat(walkInOrderRepository.findById(order.getId()).orElseThrow().isFinalCheckDone()).isTrue();
        }
    }

    @Test
    void walkInCheckPagesRenderAndDraftWorks() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        WalkInOrder order = walkIn(staff, member);

        assertThat(html(staff, "/admin/walk-in-orders/" + order.getId() + "/final-check"))
                .contains("id=\"shampooMemoOpen\"").contains("data-memo-value disabled");
        assertThat(html(staff, "/m/walk-in/" + order.getId() + "/final-check"))
                .contains("id=\"shampooMemoOpen\"").contains("先保存");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/walk-in/" + order.getId() + "/final-check/draft"))
                        .param("note", "指甲已修短"))
                .andExpect(redirectedUrl("/m/"));
        // 回到今日頁後，這張單在「進行中的現場單」點得到
        assertThat(html(staff, "/m/")).contains("/m/walk-in/" + order.getId());

        assertThat(html(staff, "/admin/walk-in-orders/" + order.getId() + "/final-check")).contains("指甲已修短");
        assertThat(html(staff, "/m/walk-in/" + order.getId())).contains("核對單已保存");
        assertThat(html(staff, "/admin/walk-in-orders")).contains("簽名結帳（已保存）");
    }

    /** 必填沒填時由共用提醒處理；送出鈕不能停用，停用的按鈕按了不會有任何反應。 */
    @Test
    void checkAndCheckoutPagesRemindInsteadOfDisablingTheButton() throws Exception {
        User staff = testData.staff();
        WalkInOrder order = walkIn(staff, testData.customer());
        Appointment a = appointment(testData.customer(), "毛孩");
        for (String url : List.of("/m/walk-in/" + order.getId() + "/final-check",
                "/admin/walk-in-orders/" + order.getId() + "/final-check",
                "/appointments/" + a.getId() + "/final-check")) {
            assertThat(html(staff, url)).contains("/js/required-reminder.js").contains("FormReminder.extra")
                    .doesNotContain("id=\"checkSubmit\" disabled").doesNotContain("submitBtn.disabled");
        }

        order.setFinalCheckDone(true);
        walkInOrderRepository.save(order);
        assertThat(html(staff, "/m/walk-in/" + order.getId() + "/checkout"))
                .contains("/js/required-reminder.js").contains("required data-label=\"付款方式\"");
    }

    @Test
    void formulaApiIsStaffOnly() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        PetResponse dog = testData.dog(customer);
        Appointment a = appointment(customer, dog.getName());

        mvc.perform(WebLogin.as(jwtUtils, staff, put("/api/admin/appointments/" + a.getId() + "/shampoo-formula"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"formula\":\"  除蚤洗劑  \"}"))
                .andExpect(status().isOk());
        assertThat(appointmentRepository.findById(a.getId()).orElseThrow().getShampooFormula()).isEqualTo("除蚤洗劑");

        String body = mvc.perform(WebLogin.as(jwtUtils, staff, get("/api/admin/appointments/" + a.getId() + "/shampoo-formula")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("除蚤洗劑");

        mvc.perform(get("/api/admin/appointments/" + a.getId() + "/shampoo-formula")
                        .header("Authorization", "Bearer " + jwtUtils.generateToken(customer.getUsername(),
                                customer.getRole().name())))
                .andExpect(status().isForbidden());

        // 顧客端的預約 API 不能帶出配方
        String mine = mvc.perform(get("/api/me/appointments")
                        .header("Authorization", "Bearer " + jwtUtils.generateToken(customer.getUsername(),
                                customer.getRole().name())))
                .andReturn().getResponse().getContentAsString();
        assertThat(mine).doesNotContain("除蚤洗劑");
    }

    private String html(User staff, String url) throws Exception {
        return mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private Appointment appointment(User customer, String petName) {
        return appointmentRepository.save(Appointment.builder()
                .user(customer)
                .petName(petName)
                .petType("DOG")
                .date(TestData.uniqueFutureDate())
                .startTime(LocalTime.NOON)
                .endTime(LocalTime.of(14, 0))
                .totalAmount(0)
                .paid(false)
                .status(AppointmentStatus.IN_PROGRESS)
                .serviceEndedDone(true)
                .finalCheckDone(false)
                .build());
    }

    private WalkInOrder walkIn(User staff, User member) {
        String code = "S" + UUID.randomUUID().toString().substring(0, 8);
        GroomingItem bath = groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("核對測試項目" + code).price(800.0)
                .performanceCategory(PerformanceCategory.OTHER).discountEligible(true).build());
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(bath.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName("現場毛孩");
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        Long id = walkInOrderService.create(req, staff.getUsername()).getId();
        WalkInOrder order = walkInOrderRepository.findById(id).orElseThrow();
        order.setServiceEndedDone(true);
        return walkInOrderRepository.save(order);
    }
}
