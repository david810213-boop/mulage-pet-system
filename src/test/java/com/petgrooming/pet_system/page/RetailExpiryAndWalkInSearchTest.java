package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.model.RetailProduct;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.RetailProductRepository;
import com.petgrooming.pet_system.service.RetailProductService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

    private String html(User staff, String url) throws Exception {
        return mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static String uniqueBarcode() {
        return "48" + String.format("%08d", System.nanoTime() % 100_000_000L);
    }
}
