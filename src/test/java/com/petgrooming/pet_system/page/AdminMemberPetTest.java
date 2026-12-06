package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 店家在會員信息頁幫會員新增毛孩。 */
class AdminMemberPetTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private PetRepository petRepository;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void staffAddsPetForMember() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();

        String detail = mvc.perform(get("/admin/customers/" + member.getUsername())
                        .cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(detail).contains("新增毛孩").contains("/admin/customers/" + member.getUsername() + "/pets/new");

        String form = mvc.perform(get("/admin/customers/" + member.getUsername() + "/pets/new")
                        .cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        // 帳號裡的特殊字元（例如 @）在網址中會被編碼
        assertThat(form).contains("新增毛孩").contains("action=\"/admin/customers/"
                + java.net.URLEncoder.encode(member.getUsername(), java.nio.charset.StandardCharsets.UTF_8) + "/pets\"");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/customers/" + member.getUsername() + "/pets"))
                        .param("petType", "DOG")
                        .param("name", "代填小黑")
                        .param("breed", "柴犬")
                        .param("weight", "9.5")
                        .param("age", "3")
                        .param("coatType", "SHORT"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/admin/customers/*"));

        List<Pet> pets = petRepository.findAll().stream()
                .filter(p -> "代填小黑".equals(p.getName())).toList();
        assertThat(pets).hasSize(1);
        assertThat(pets.get(0).getOwner().getId()).isEqualTo(member.getId());
    }

    @Test
    void missingRequiredFieldStaysOnForm() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();

        String page = mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/customers/" + member.getUsername() + "/pets"))
                        .param("petType", "CAT")
                        .param("name", "沒填品種"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(page).contains("新增毛孩");
        assertThat(petRepository.findAll()).noneMatch(p -> "沒填品種".equals(p.getName()));
    }

    @Test
    void analysisPageRendersDonutCharts() throws Exception {
        User staff = testData.staff();
        testData.customer();
        String page = mvc.perform(get("/admin/customers").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(page).contains("class=\"ca-donut\"").contains("data-count=").contains("會員分析甜甜圈圖與長條圖")
                .contains("會員組成").contains("會員卡等級").contains("餘額高但久未回訪").contains("會員卡 30 天內到期")
                .doesNotContain("hbarCard");
    }

    @Test
    void cannotAddPetToStaffAccount() throws Exception {
        User staff = testData.staff();
        mvc.perform(get("/admin/customers/" + staff.getUsername() + "/pets/new")
                        .cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().is3xxRedirection());
    }
}
