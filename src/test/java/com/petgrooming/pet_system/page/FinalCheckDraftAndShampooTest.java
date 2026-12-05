package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.FinalCheckDraft;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 核對頁「先保存」與洗劑配方：四個核對頁都打開過，保存的備注與配方會帶回頁面，
 * 完成核對後配方存在預約／現場單、草稿刪除；配方只有員工看得到。
 */
class FinalCheckDraftAndShampooTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AppointmentRepository appointmentRepository;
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
    void appointmentDraftThenFinalCheckKeepsFormula() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        PetResponse dog = testData.dog(customer);
        Appointment previous = appointment(customer, dog.getName());
        previous.setShampooFormula("燕麥洗劑 1:5");
        appointmentRepository.save(previous);
        Appointment current = appointment(customer, dog.getName());

        String page = html(staff, "/appointments/" + current.getId() + "/final-check");
        assertThat(page).contains("洗劑配方").contains("燕麥洗劑 1:5").contains("沿用上次").contains("保存核對單");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/appointments/" + current.getId() + "/final-check/draft"))
                        .param("note", "耳朵乾淨")
                        .param("shampooFormula", "燕麥洗劑 1:4＋護毛素"))
                .andExpect(status().is3xxRedirection());

        page = html(staff, "/appointments/" + current.getId() + "/final-check");
        assertThat(page).contains("耳朵乾淨").contains("燕麥洗劑 1:4＋護毛素").contains("保存");
        assertThat(html(staff, "/m/appointments/" + current.getId() + "/final-check"))
                .contains("耳朵乾淨").contains("燕麥洗劑 1:4＋護毛素");
        assertThat(html(staff, "/m/appointments/" + current.getId())).contains("核對單已保存");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/appointments/" + current.getId() + "/final-check"))
                        .param("note", "耳朵乾淨")
                        .param("shampooFormula", "燕麥洗劑 1:4＋護毛素")
                        .param("signatureData", TestData.SIGNATURE))
                .andExpect(status().is3xxRedirection());

        Appointment done = appointmentRepository.findById(current.getId()).orElseThrow();
        assertThat(done.isFinalCheckDone()).isTrue();
        assertThat(done.getShampooFormula()).isEqualTo("燕麥洗劑 1:4＋護毛素");
        assertThat(draftRepository.findByOrderTypeAndOrderId(FinalCheckDraft.APPOINTMENT, current.getId())).isEmpty();

        assertThat(html(staff, "/admin/customers/" + customer.getUsername()))
                .contains("歷次洗劑配方").contains("燕麥洗劑 1:4＋護毛素").contains("燕麥洗劑 1:5");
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

    @Test
    void walkInCheckPagesRenderAndDraftWorks() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        WalkInOrder order = walkIn(staff, member);

        assertThat(html(staff, "/admin/walk-in-orders/" + order.getId() + "/final-check")).contains("洗劑配方");
        assertThat(html(staff, "/m/walk-in/" + order.getId() + "/final-check")).contains("洗劑配方").contains("先保存");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/walk-in/" + order.getId() + "/final-check/draft"))
                        .param("shampooFormula", "低敏洗劑"))
                .andExpect(status().is3xxRedirection());

        assertThat(html(staff, "/admin/walk-in-orders/" + order.getId() + "/final-check")).contains("低敏洗劑");
        assertThat(html(staff, "/m/walk-in/" + order.getId())).contains("核對單已保存");
        assertThat(html(staff, "/admin/walk-in-orders")).contains("簽名結帳（已保存）");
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
