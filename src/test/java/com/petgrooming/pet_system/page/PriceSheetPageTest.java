package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.BreedGroupView;
import com.petgrooming.pet_system.dto.PetRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.PriceSheetSummary;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.dto.WalkInOrderResponse;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.OperationLog;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.OperationLogRepository;
import com.petgrooming.pet_system.service.PetService;
import com.petgrooming.pet_system.service.PriceSheetCsv;
import com.petgrooming.pet_system.service.PriceSheetService;
import com.petgrooming.pet_system.service.WalkInOrderCheckService;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 「品種價目表」後台頁面與 API、核對頁的改價欄位、結帳編輯只限員工。 */
class PriceSheetPageTest extends IntegrationTestBase {

    private static final String PAGE = "/admin/price-sheets";
    private static final String API = "/api/admin/price-sheets";
    private static final String SHEET = """
            {"petType":"DOG","name":"%s","allBreeds":false,"breeds":["頁面測試犬"],
             "services":[{"name":"頁面測試洗澡","kind":"BATH","coat":null,"bookable":true,"memberDiscount":true,"description":""}],
             "rows":[{"maxKg":5,"cells":[{"price":%s,"priceMax":null}]}]}""";

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private PriceSheetService priceSheetService;
    @Autowired private PetService petService;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private WalkInOrderCheckService walkInOrderCheckService;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private OperationLogRepository operationLogRepository;

    private MockMvc mvc;
    private User admin;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        admin = testData.admin();
    }

    @AfterEach
    void cleanUp() {
        priceSheetService.list().forEach(sheet -> priceSheetService.delete(sheet.id()));
    }

    @Test
    void adminCreatesEditsAndDeletesASheet() throws Exception {
        send(post(API), SHEET.formatted("頁面測試", 500)).andExpect(status().isCreated());
        PriceSheetSummary sheet = priceSheetService.list().get(0);

        mvc.perform(get(PAGE).cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("狗｜頁面測試")))
                .andExpect(content().string(containsString("頁面測試犬")));
        mvc.perform(get(PAGE + "/edit").param("id", sheet.id().toString()).cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-id=\"" + sheet.id() + "\"")))
                .andExpect(content().string(containsString("[[\"BATH\",")));
        mvc.perform(get(API + "/" + sheet.id()).cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].cells[0].price").value(500));

        send(put(API + "/" + sheet.id()), SHEET.formatted("頁面測試", 650)).andExpect(status().isOk());
        OperationLog log = operationLogRepository.findAll().stream()
                .filter(entry -> "UPDATE_PRICE_SHEET".equals(entry.getAction())).reduce((a, b) -> b).orElseThrow();
        assertThat(log.getDetail()).contains("$500 → $650");
        assertThat(log.getActionLabel()).isEqualTo("更新品種價目表");

        mvc.perform(WebLogin.as(jwtUtils, admin, delete(API + "/" + sheet.id()))).andExpect(status().isNoContent());
        assertThat(priceSheetService.list()).isEmpty();
    }

    @Test
    void invalidContentIsExplained() throws Exception {
        send(post(API), SHEET.formatted("頁面測試", 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("價格必須大於 0")));
        send(post(API), SHEET.formatted("", 500)).andExpect(status().isBadRequest());
        assertThat(priceSheetService.list()).isEmpty();
    }

    @Test
    void csvSavedByExcelInBig5CanBeImportedAndExported() throws Exception {
        String csv = String.join(",", PriceSheetCsv.HEADER) + "\r\n"
                + "狗,匯入測試,頁面測試犬、頁面測試犬二,頁面測試洗澡,洗澡,,5,500,600,是,否,含剪指甲\r\n";
        mvc.perform(multipart(API + "/import")
                        .file(new MockMultipartFile("file", "a.csv", "text/csv", csv.getBytes(Charset.forName("Big5"))))
                        .cookie(WebLogin.cookie(jwtUtils, admin)).header("X-CSRF-Token", WebLogin.CSRF))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));

        mvc.perform(get(PAGE + "/export").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(
                        "狗,匯入測試,頁面測試犬、頁面測試犬二,頁面測試洗澡,洗澡,,5.0,500,600,是,否,含剪指甲")));
    }

    /** 整份換新：檔案沒有的同物種價目表移除，不分品種的加購表保留；品種選單依分類分組、照檔案順序。 */
    @Test
    void replaceAllRemovesSheetsMissingFromTheFile() throws Exception {
        send(post(API), SHEET.formatted("舊價目表", 500)).andExpect(status().isCreated());
        send(post(API), SHEET.formatted("加購", 300).replace("\"allBreeds\":false,\"breeds\":[\"頁面測試犬\"]",
                "\"allBreeds\":true,\"breeds\":[]").replace("頁面測試洗澡", "頁面測試加購")).andExpect(status().isCreated());
        String csv = String.join(",", PriceSheetCsv.HEADER) + "\r\n"
                + "狗,乙犬,乙犬,頁面測試洗澡,洗澡,,5,700,,是,是,,,長毛犬種\r\n"
                + "狗,甲犬,頁面測試犬,頁面測試洗澡,洗澡,,5,600,,是,是,,,長毛犬種\r\n";
        MockMultipartFile file = new MockMultipartFile("file", "a.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        mvc.perform(multipart(API + "/import").file(file)
                        .cookie(WebLogin.cookie(jwtUtils, admin)).header("X-CSRF-Token", WebLogin.CSRF))
                .andExpect(status().isConflict());
        mvc.perform(multipart(API + "/import").file(file).param("replaceAll", "true")
                        .cookie(WebLogin.cookie(jwtUtils, admin)).header("X-CSRF-Token", WebLogin.CSRF))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.removed[0]").value("舊價目表"));

        assertThat(priceSheetService.list()).extracting(PriceSheetSummary::name)
                .containsExactlyInAnyOrder("乙犬", "甲犬", "加購");
        assertThat(priceSheetService.breedGroups(PetType.DOG))
                .containsExactly(new BreedGroupView("長毛犬種", List.of("乙犬", "頁面測試犬")));
    }

    @Test
    void onlyAdminCanManageSheets() throws Exception {
        User staff = testData.staff();
        mvc.perform(get(PAGE).cookie(WebLogin.cookie(jwtUtils, staff))).andExpect(status().is3xxRedirection());
        mvc.perform(WebLogin.as(jwtUtils, staff, post(API)).contentType(MediaType.APPLICATION_JSON)
                .content(SHEET.formatted("頁面測試", 500))).andExpect(status().isForbidden());
    }

    @Test
    void finalCheckPagesOfferPriceInputForOnsiteQuote() throws Exception {
        send(post(API), SHEET.formatted("頁面測試", 500)).andExpect(status().isCreated());
        GroomingItem quote = groomingItemRepository.findByIsDeletedFalseAndServiceNameIsNotNull().stream()
                .filter(GroomingItem::isOnsiteQuote).findFirst().orElseThrow();
        User staff = testData.staff();
        WalkInOrderResponse order = walkInOrder(staff, quote);
        Long itemId = order.getItems().get(0).getItemId();

        mvc.perform(get("/admin/walk-in-orders/" + order.getId() + "/final-check").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/admin/walk-in-orders/" + order.getId() + "/adjust-price")))
                .andExpect(content().string(containsString("請填現場評估金額")));
        mvc.perform(get("/m/walk-in/" + order.getId() + "/final-check").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/m/walk-in/" + order.getId() + "/items/" + itemId + "/price")));

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/walk-in/" + order.getId() + "/items/" + itemId + "/price"))
                .param("price", "1800").param("from", "check"))
                .andExpect(redirectedUrl("/m/walk-in/" + order.getId() + "/final-check"));
        mvc.perform(get("/admin/walk-in-orders/" + order.getId() + "/final-check").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(content().string(containsString("1800")))
                .andExpect(content().string(not(containsString("請填現場評估金額"))));
        assertThat(operationLogRepository.findAll().stream()
                .filter(entry -> "ADJUST_PRICE".equals(entry.getAction())).map(OperationLog::getDetail))
                .anyMatch(detail -> detail.contains("$0 → $1800"));
    }

    /** 顧客的 LINE 登入也能呼叫網頁路徑，結帳前編輯項目只限員工。 */
    @Test
    void customersCannotEditCheckoutItems() throws Exception {
        String token = jwtUtils.generateToken(testData.customer().getUsername(), UserRole.CUSTOMER.name(), "LIFF", null);
        for (String action : List.of("add-retail-item", "add-grooming-item", "add-custom-item", "remove-item", "adjust-price")) {
            mvc.perform(post("/payments/checkout/1/" + action).header("Authorization", "Bearer " + token)
                            .param("itemId", "1").param("price", "1").param("groomingItemId", "1")
                            .param("retailProductId", "1").param("quantity", "1").param("itemName", "x"))
                    .andExpect(redirectedUrl("/dashboard?error=forbidden"));
        }
    }

    private ResultActions send(MockHttpServletRequestBuilder request,
                               String json) throws Exception {
        return mvc.perform(WebLogin.as(jwtUtils, admin, request).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private WalkInOrderResponse walkInOrder(User staff, GroomingItem item) {
        User owner = testData.customer();
        PetRequest pet = new PetRequest();
        pet.setName("評估");
        pet.setPetType(PetType.DOG);
        pet.setBreed("頁面測試犬");
        pet.setWeight(30.0);
        pet.setAge(3.0);
        PetResponse saved = petService.addPet(owner.getUsername(), pet);
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(item.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(owner.getUsername());
        req.setPetName(saved.getName());
        req.setItems(List.of(line));
        WalkInOrderResponse order = walkInOrderService.create(req, staff.getUsername());
        walkInOrderCheckService.endService(order.getId(), staff.getUsername());
        return order;
    }
}
