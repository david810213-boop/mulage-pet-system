package com.petgrooming.pet_system.page;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.model.MemberTier;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.MemberTierRepository;
import com.petgrooming.pet_system.repository.WalletPolicyRepository;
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

/** 「會員卡設定」頁面與 API、顧客錢包的儲值規則，以及既有店家的五個等級有寫進資料庫。 */
class MemberTierPageTest extends IntegrationTestBase {

    private static final String API = "/api/admin/member-tiers";
    private static final String TIER = """
            {"name":"頁面測試卡","minAmount":123456,"discountPercent":%d,"bonus":0,"validMonths":12,
             "memberPrice":false,"retailPercent":null,"available":true}""";

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private MemberTierRepository memberTierRepository;
    @Autowired private WalletPolicyRepository walletPolicyRepository;

    private MockMvc mvc;
    private User admin;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        admin = testData.admin();
    }

    @AfterEach
    void cleanUp() {
        memberTierRepository.findAll().stream().filter(tier -> tier.getMinAmount() == 123456)
                .forEach(memberTierRepository::delete);
        walletPolicyRepository.deleteAll();
    }

    @Test
    void existingStoreSeesItsCurrentRules() throws Exception {
        mvc.perform(get("/api/wallet/top-up-rules").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minTopUp").value(5000))
                .andExpect(jsonPath("$.tiers", hasSize(5)))
                .andExpect(jsonPath("$.tiers[0].name").value("村民優惠方案"))
                .andExpect(jsonPath("$.tiers[0].bonus").value(200))
                .andExpect(jsonPath("$.tiers[0].validMonths").isEmpty())
                .andExpect(jsonPath("$.tiers[4].name").value("慕沐村VIP"))
                .andExpect(jsonPath("$.tiers[4].discountPercent").value(85));
        mvc.perform(get("/admin/member-tiers").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("慕沐村VIP")))
                .andExpect(content().string(containsString("新增等級")));
    }

    @Test
    void walletAndImportPagesListTheTiers() throws Exception {
        String customer = testData.customer().getUsername();
        mvc.perform(get("/admin/wallets/" + customer).cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-amount=\"15000\"")))
                .andExpect(content().string(containsString("88折")));
        mvc.perform(get("/admin/customers/" + customer).cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"DIAMOND\"")));
        mvc.perform(get("/admin/member-import").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("村民優惠方案、普卡、金卡、鑽石卡、慕沐村VIP")));
    }

    @Test
    void adminManagesTiersAndMinimumTopUp() throws Exception {
        mvc.perform(WebLogin.as(jwtUtils, admin, post(API)).contentType(MediaType.APPLICATION_JSON)
                .content(TIER.formatted(90))).andExpect(status().isCreated());
        MemberTier tier = memberTierRepository.findAll().stream()
                .filter(t -> t.getMinAmount() == 123456).findFirst().orElseThrow();
        mvc.perform(WebLogin.as(jwtUtils, admin, put(API + "/" + tier.getId())).contentType(MediaType.APPLICATION_JSON)
                .content(TIER.formatted(40))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("50 到 100")));
        mvc.perform(WebLogin.as(jwtUtils, admin, put(API + "/" + tier.getId())).contentType(MediaType.APPLICATION_JSON)
                .content(TIER.formatted(88))).andExpect(status().isNoContent());
        mvc.perform(WebLogin.as(jwtUtils, admin, delete(API + "/" + tier.getId()))).andExpect(status().isNoContent());

        mvc.perform(WebLogin.as(jwtUtils, admin, put(API + "/min-top-up")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":3000}")).andExpect(status().isNoContent());
        mvc.perform(get("/api/wallet/top-up-rules").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(jsonPath("$.minTopUp").value(3000));
    }

    @Test
    void staffCannotChangeTiers() throws Exception {
        User staff = testData.staff();
        mvc.perform(get("/admin/member-tiers").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().is3xxRedirection());
        mvc.perform(WebLogin.as(jwtUtils, staff, post(API)).contentType(MediaType.APPLICATION_JSON)
                .content(TIER.formatted(90))).andExpect(status().isForbidden());
    }
}
