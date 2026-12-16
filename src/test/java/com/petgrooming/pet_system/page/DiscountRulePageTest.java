package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.model.DiscountRule;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.DiscountRuleRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 「優惠規則」頁面與 API：只有管理員能改。 */
class DiscountRulePageTest extends IntegrationTestBase {

    private static final String API = "/api/admin/discount-rules";
    private static final String NAME = "頁面測試優惠";
    private static final String RULE = """
            {"type":"CAMPAIGN","name":"頁面測試優惠","petType":null,"percent":%d,"scope":"ALL","fullGroomOnly":false,
             "roundTail":false,"startDate":"2098-12-18","endDate":"2099-01-03"}""";

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private DiscountRuleRepository discountRuleRepository;

    private MockMvc mvc;
    private User admin;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        admin = testData.admin();
    }

    @AfterEach
    void cleanUp() {
        discountRuleRepository.findAll().stream().filter(r -> r.getName().equals(NAME)).forEach(discountRuleRepository::delete);
    }

    @Test
    void adminManagesOffers() throws Exception {
        mvc.perform(WebLogin.as(jwtUtils, admin, post(API)).contentType(MediaType.APPLICATION_JSON).content(RULE.formatted(80)))
                .andExpect(status().isCreated());
        DiscountRule rule = discountRuleRepository.findAll().stream().filter(r -> r.getName().equals(NAME)).findFirst().orElseThrow();
        mvc.perform(get("/admin/discount-rules").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("多貓優惠")))
                .andExpect(content().string(containsString("8 折")))
                .andExpect(content().string(containsString("還沒開始")))
                .andExpect(content().string(containsString("value=\"2098-12-18\"")));

        mvc.perform(WebLogin.as(jwtUtils, admin, put(API + "/" + rule.getId())).contentType(MediaType.APPLICATION_JSON)
                .content(RULE.formatted(5))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("10 到 99")));
        mvc.perform(WebLogin.as(jwtUtils, admin, put(API + "/" + rule.getId())).contentType(MediaType.APPLICATION_JSON)
                .content(RULE.formatted(75))).andExpect(status().isNoContent());
        assertThat(discountRuleRepository.findById(rule.getId()).orElseThrow().getPercent()).isEqualTo(75);
        mvc.perform(WebLogin.as(jwtUtils, admin, delete(API + "/" + rule.getId()))).andExpect(status().isNoContent());
    }

    @Test
    void staffCannotChangeOffers() throws Exception {
        User staff = testData.staff();
        mvc.perform(get("/admin/discount-rules").cookie(WebLogin.cookie(jwtUtils, staff))).andExpect(status().is3xxRedirection());
        mvc.perform(WebLogin.as(jwtUtils, staff, post(API)).contentType(MediaType.APPLICATION_JSON).content(RULE.formatted(80)))
                .andExpect(status().isForbidden());
    }

    @Test
    void rewashListShowsTheCurrentRule() throws Exception {
        mvc.perform(get("/admin/cat-rewash").cookie(WebLogin.cookie(jwtUtils, testData.staff())))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("距上次洗澡未滿 90 天再次預約洗澡，結帳會自動打 9 折。")))
                .andExpect(content().string(containsString("已超過90天")));
    }
}
