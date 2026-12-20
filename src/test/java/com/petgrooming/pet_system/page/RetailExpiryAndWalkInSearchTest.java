package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.model.RetailProduct;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.RetailProductRepository;
import com.petgrooming.pet_system.service.InventoryImportService;
import com.petgrooming.pet_system.service.RetailProductService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 現場開單的零售商品可以搜尋；零售商品可以記錄效期，90 天內到期或已過期會提醒。 */
class RetailExpiryAndWalkInSearchTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private RetailProductRepository retailProductRepository;
    @Autowired private RetailProductService retailProductService;
    @Autowired private InventoryImportService inventoryImportService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void walkInPagesHaveRetailSearch() throws Exception {
        String barcode = uniqueBarcode();
        retailProductRepository.save(RetailProduct.builder()
                .name("開單搜尋測試" + barcode).price(500).stockQuantity(2).barcode(barcode).build());
        User staff = testData.staff();

        assertThat(html(staff, "/admin/walk-in-orders"))
                .contains("/js/select-search.js")
                .contains("輸入商品名稱或條碼搜尋")
                .contains("\"barcode\":\"" + barcode + "\"");
        assertThat(html(staff, "/m/walk-in/new?guest=1"))
                .contains("id=\"retailSearch\"")
                .contains("data-keywords=\"開單搜尋測試" + barcode + " " + barcode + "\"");
    }

    @Test
    void expiryStatus() {
        LocalDate today = LocalDate.of(2026, 12, 20);
        assertThat(RetailProductService.expiryStatus(null, today)).isNull();
        assertThat(RetailProductService.expiryStatus(today.minusDays(1), today)).isEqualTo("已過期");
        assertThat(RetailProductService.expiryStatus(today, today)).isEqualTo("快到期");
        assertThat(RetailProductService.expiryStatus(today.plusDays(90), today)).isEqualTo("快到期");
        assertThat(RetailProductService.expiryStatus(today.plusDays(91), today)).isNull();
    }

    @Test
    void webCreateAndUpdateExpiry() throws Exception {
        User staff = testData.staff();
        String barcode = uniqueBarcode();
        LocalDate soon = LocalDate.now().plusDays(30);
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/retail-products/create"))
                        .param("name", "效期測試" + barcode).param("price", "300")
                        .param("barcode", barcode).param("expiryDate", soon.toString()))
                .andExpect(status().is3xxRedirection());
        RetailProduct p = retailProductRepository.findByBarcode(barcode).orElseThrow();
        assertThat(p.getExpiryDate()).isEqualTo(soon);

        String page = html(staff, "/admin/retail-products");
        assertThat(page).contains("id=\"expiryAlert\"").contains("效期測試" + barcode)
                .contains("id=\"expiryFilter\"").contains("快到期");

        // 儲存其他欄位時沒帶效期欄位（舊表單）＝不動效期
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/retail-products/" + p.getId() + "/update"))
                        .param("name", p.getName()).param("price", "320").param("barcode", barcode))
                .andExpect(status().is3xxRedirection());
        assertThat(retailProductRepository.findById(p.getId()).orElseThrow().getExpiryDate()).isEqualTo(soon);

        // 表單有效期欄位且留空＝清除
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/retail-products/" + p.getId() + "/update"))
                        .param("name", p.getName()).param("price", "320").param("barcode", barcode)
                        .param("withExpiry", "true").param("expiryDate", ""))
                .andExpect(status().is3xxRedirection());
        assertThat(retailProductRepository.findById(p.getId()).orElseThrow().getExpiryDate()).isNull();
    }

    @Test
    void mobileSetsExpiry() throws Exception {
        User staff = testData.staff();
        String barcode = uniqueBarcode();
        RetailProduct p = retailProductRepository.save(RetailProduct.builder()
                .name("手機效期測試" + barcode).price(200).stockQuantity(1).barcode(barcode).build());
        LocalDate past = LocalDate.now().minusDays(3);

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/retail/" + p.getId() + "/expiry"))
                        .param("expiryDate", past.toString()))
                .andExpect(status().is3xxRedirection());
        assertThat(retailProductRepository.findById(p.getId()).orElseThrow().getExpiryDate()).isEqualTo(past);

        assertThat(html(staff, "/m/retail"))
                .contains("id=\"sheetExp\"")
                .contains("id=\"expFilter\"")
                .contains("已過期");
        assertThat(retailProductService.listExpiringSoon(LocalDate.now()))
                .extracting(RetailProduct::getId).contains(p.getId());
    }

    @Test
    void csvImportReadsExpiryColumn() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 6);
        String withDate = "效期匯入" + tag;
        String bad = "效期錯誤" + tag;
        String oldFormat = "舊格式效期" + tag;
        String csv = "名稱,條碼,售價,成本,庫存,說明,會員價,效期\n"
                + withDate + ",,450,200,3,,,2027/6/30\n"
                + bad + ",,300,100,2,,,2027/13/01\n"
                + oldFormat + ",,300,100,2,,280\n";
        var result = inventoryImportService.importRetail(csvFile(csv));

        assertThat(result.getSucceeded()).isEqualTo(2);
        assertThat(result.getRowErrors()).singleElement().asString().contains("第 2 列").contains("效期格式錯誤");
        RetailProduct created = retailProductRepository.findFirstByNameAndIsDeletedFalse(withDate).orElseThrow();
        assertThat(created.getExpiryDate()).isEqualTo(LocalDate.of(2027, 6, 30));
        assertThat(retailProductRepository.findFirstByNameAndIsDeletedFalse(bad)).isEmpty();
        RetailProduct old = retailProductRepository.findFirstByNameAndIsDeletedFalse(oldFormat).orElseThrow();
        assertThat(old.getExpiryDate()).isNull();

        // 已存在的商品：沒有效期欄不動；有效期欄就更新；留空清除
        retailProductService.setExpiryDate(old.getId(), LocalDate.of(2027, 1, 1));
        inventoryImportService.importRetail(csvFile("h\n" + oldFormat + ",,300,100,2,,280\n"));
        assertThat(retailProductRepository.findById(old.getId()).orElseThrow().getExpiryDate())
                .isEqualTo(LocalDate.of(2027, 1, 1));
        inventoryImportService.importRetail(csvFile("h\n" + oldFormat + ",,300,100,2,,280,2027-02-03\n"));
        assertThat(retailProductRepository.findById(old.getId()).orElseThrow().getExpiryDate())
                .isEqualTo(LocalDate.of(2027, 2, 3));
        inventoryImportService.importRetail(csvFile("h\n" + created.getName() + ",,450,200,3,,,\n"));
        assertThat(retailProductRepository.findById(created.getId()).orElseThrow().getExpiryDate()).isNull();
    }

    private static MockMultipartFile csvFile(String csv) {
        return new MockMultipartFile("file", "retail.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
    }

    private String html(User staff, String url) throws Exception {
        return mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static String uniqueBarcode() {
        return "48" + String.format("%08d", System.nanoTime() % 100_000_000L);
    }
}
