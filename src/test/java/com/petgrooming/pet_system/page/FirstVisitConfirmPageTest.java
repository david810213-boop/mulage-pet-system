package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.FirstVisitConfirmSettingRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.service.FirstVisitConfirmService;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.nio.charset.StandardCharsets;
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
import org.springframework.web.context.WebApplicationContext;

/** 首次體驗資格確認的畫面：四個核對頁、毛孩檔案標記、總開關、顧客端提示。 */
class FirstVisitConfirmPageTest extends IntegrationTestBase {

    private static final String RADIO = "name=\"firstVisitAnswer\"";

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private FirstVisitConfirmService confirmService;
    @Autowired private FirstVisitConfirmSettingRepository settingRepository;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private PetRepository petRepository;

    private MockMvc mvc;
    private User staff;
    private User customer;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        confirmService.setRequired(true, "test");
        staff = testData.staff();
        customer = testData.customer();
    }

    @AfterEach
    void resetSetting() {
        settingRepository.deleteAll();
    }

    @Test
    void webAppointmentCheckAsksAndRecordsTheAnswer() throws Exception {
        PetResponse cat = testData.cat(customer);
        Long id = appointment(cat, "CAT");
        String url = "/appointments/" + id + "/final-check";
        assertThat(html(url)).contains(RADIO).contains("上次洗澡日期");
        assertThat(html("/m" + url)).contains(RADIO).contains("上次洗澡日期");

        // 沒選：留在核對頁，備注還在
        String blocked = mvc.perform(WebLogin.as(jwtUtils, staff, post(url))
                        .param("note", "耳朵乾淨").param("signatureData", TestData.SIGNATURE))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(blocked).contains("請先選擇").contains("耳朵乾淨").contains(RADIO);

        LocalDate bath = LocalDate.now().minusDays(20);
        mvc.perform(WebLogin.as(jwtUtils, staff, post(url))
                        .param("note", "耳朵乾淨").param("signatureData", TestData.SIGNATURE)
                        .param("firstVisitAnswer", "VISITED_BEFORE").param("lastBathDate", bath.toString()))
                .andExpect(status().is3xxRedirection());
        assertThat(appointmentRepository.findById(id).orElseThrow().isFinalCheckDone()).isTrue();
        Pet marked = petRepository.findById(cat.getId()).orElseThrow();
        assertThat(marked.isVisitedBeforeSystem()).isTrue();
        assertThat(marked.getLastBathBeforeSystem()).isEqualTo(bath);
    }

    @Test
    void draftKeepsTheAnswerAndCatBathDate() throws Exception {
        PetResponse cat = testData.cat(customer);
        Long id = appointment(cat, "CAT");
        LocalDate bath = LocalDate.now().minusDays(30);

        // 網頁版先保存：只選了答案和日期也能保存，毛孩檔案先不動
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/appointments/" + id + "/final-check/draft"))
                        .param("note", "").param("firstVisitAnswer", "VISITED_BEFORE")
                        .param("lastBathDate", bath.toString()))
                .andExpect(status().is3xxRedirection());
        assertThat(petRepository.findById(cat.getId()).orElseThrow().isVisitedBeforeSystem()).isFalse();
        for (String url : List.of("/appointments/" + id + "/final-check", "/m/appointments/" + id + "/final-check")) {
            assertThat(html(url)).as(url)
                    .containsPattern("value=\"VISITED_BEFORE\"[^>]*checked")
                    .contains("value=\"" + bath + "\"")
                    .doesNotContain("data-fv-bath hidden");
        }

        // 手機版現場單先保存「第一次來店」：不帶日期
        PetResponse cat2 = testData.cat(customer);
        Long order = walkIn(cat2.getName());
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/walk-in/" + order + "/final-check/draft"))
                        .param("note", "毛有點打結").param("firstVisitAnswer", "FIRST_VISIT")
                        .param("lastBathDate", bath.toString()))
                .andExpect(status().is3xxRedirection());
        String page = html("/admin/walk-in-orders/" + order + "/final-check");
        assertThat(page).containsPattern("value=\"FIRST_VISIT\"[^>]*checked")
                .doesNotContain("value=\"" + bath + "\"");
    }

    @Test
    void mobileWalkInCheckAsksAndRecordsTheAnswer() throws Exception {
        PetResponse dog = testData.dog(customer);
        Long id = walkIn(dog.getName());
        assertThat(html("/admin/walk-in-orders/" + id + "/final-check")).contains(RADIO);
        assertThat(html("/m/walk-in/" + id + "/final-check")).contains(RADIO).doesNotContain("上次洗澡日期");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/walk-in/" + id + "/final-check"))
                        .param("note", "良好").param("signatureData", TestData.SIGNATURE)
                        .param("firstVisitAnswer", "FIRST_VISIT").param("lastBathDate", ""))
                .andExpect(redirectedUrl("/m/walk-in/" + id + "/checkout"));

        assertThat(walkInOrderRepository.findById(id).orElseThrow().isFinalCheckDone()).isTrue();
        assertThat(petRepository.findById(dog.getId()).orElseThrow().isVisitedBeforeSystem()).isFalse();
    }

    @Test
    void petFileCanMarkAndUnmark() throws Exception {
        PetResponse dog = testData.dog(customer);
        assertThat(html("/admin/pets/" + dog.getId() + "/edit")).contains("老客戶標記");
        assertThat(html("/m/pets/" + dog.getId())).contains("老客戶標記");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/pets/" + dog.getId() + "/visited-before"))
                        .param("visitedBefore", "true"))
                .andExpect(redirectedUrl("/m/pets/" + dog.getId()));
        assertThat(petRepository.findById(dog.getId()).orElseThrow().isVisitedBeforeSystem()).isTrue();

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/pets/" + dog.getId() + "/visited-before")))
                .andExpect(redirectedUrl("/admin/pets/" + dog.getId() + "/edit"));
        assertThat(petRepository.findById(dog.getId()).orElseThrow().isVisitedBeforeSystem()).isFalse();
    }

    @Test
    void onlyAdminCanSwitchOff() throws Exception {
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/first-visit-confirm")).param("enabled", "false"));
        assertThat(confirmService.isRequired()).isTrue();

        User admin = testData.admin();
        mvc.perform(WebLogin.as(jwtUtils, admin, post("/admin/first-visit-confirm")).param("enabled", "false"))
                .andExpect(redirectedUrl("/admin#first-visit"));
        assertThat(confirmService.isRequired()).isFalse();
        String home = mvc.perform(WebLogin.as(jwtUtils, admin, get("/admin"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(home).contains("首次體驗資格確認").contains("開啟店員確認");
    }

    @Test
    void customerSeesHintInsteadOfDiscountedPrice() throws Exception {
        PetResponse dog = testData.dog(customer);

        mvc.perform(get("/api/pets/" + dog.getId() + "/discount-status").header("Authorization",
                        "Bearer " + jwtUtils.generateToken(customer.getUsername(), customer.getRole().name())))
                .andExpect(jsonPath("$.firstVisitEligible").value(true))
                .andExpect(jsonPath("$.specialDiscountLabel").value("首次來店享 9 折，到店確認資格後套用"))
                .andExpect(jsonPath("$.specialDiscountRate").isEmpty());
    }

    private String html(String url) throws Exception {
        return mvc.perform(WebLogin.as(jwtUtils, staff, get(url))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private Long appointment(PetResponse pet, String petType) {
        return appointmentRepository.save(Appointment.builder()
                .user(customer).petName(pet.getName()).petType(petType)
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .totalAmount(0).paid(false).status(AppointmentStatus.IN_PROGRESS)
                .serviceEndedDone(true).finalCheckDone(false)
                .build()).getId();
    }

    private Long walkIn(String petName) {
        String code = "V" + UUID.randomUUID().toString().substring(0, 8);
        groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("首次確認測試項目" + code).price(800.0)
                .performanceCategory(PerformanceCategory.OTHER).discountEligible(true).build());
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(code);
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(customer.getUsername());
        req.setPetName(petName);
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        Long id = walkInOrderService.create(req, staff.getUsername()).getId();
        WalkInOrder order = walkInOrderRepository.findById(id).orElseThrow();
        order.setServiceEndedDone(true);
        walkInOrderRepository.save(order);
        return id;
    }
}
