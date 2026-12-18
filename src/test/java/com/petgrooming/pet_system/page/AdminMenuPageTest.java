package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.AdminMenuGroup;
import com.petgrooming.pet_system.model.StoreProfile;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.AdminMenuService;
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

/** 「後台管理」選單：側欄只列分類，每一頁都打得開，上方有同類頁面的切換按鈕。 */
class AdminMenuPageTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AdminMenuService adminMenuService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void everyPageOpensAndLinksToItsGroup() throws Exception {
        User admin = testData.admin();
        for (AdminMenuGroup group : adminMenuService.groups()) {
            for (AdminMenuGroup.Page page : group.pages()) {
                var response = mvc.perform(WebLogin.as(jwtUtils, admin, get(page.path())))
                        .andExpect(status().isOk())
                        .andExpect(content().string(containsString("data-paths=\"" + group.paths() + "\"")));
                if (group.pages().size() == 1) {
                    response.andExpect(content().string(not(containsString("class=\"page-tabs\""))));
                    continue;
                }
                response.andExpect(content().string(containsString(
                        "aria-current=\"page\" class=\"is-active\">" + page.label() + "</a>")));
                for (AdminMenuGroup.Page sibling : group.pages()) {
                    response.andExpect(content().string(containsString("<a href=\"" + sibling.path() + "\"")));
                }
            }
        }
    }

    @Test
    void mobileMorePageListsTheSameGroups() throws Exception {
        var response = mvc.perform(WebLogin.as(jwtUtils, testData.admin(), get("/m/more"))).andExpect(status().isOk());
        for (AdminMenuGroup group : adminMenuService.groups()) {
            response.andExpect(content().string(containsString(">" + group.label() + "</span>")));
        }
    }

    @Test
    void staffDoNotSeeLinksToAdminOnlyPages() throws Exception {
        mvc.perform(WebLogin.as(jwtUtils, testData.staff(), get("/admin/member-import")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/admin/data-export"))));
    }

    @Test
    void onlyTheOriginalStoreCallsTheAssistantMuma() {
        StoreProfile store = new StoreProfile();
        assertThat(store.assistantName()).isEqualTo("AI 小助手");
        store.setLegacyStore(true);
        assertThat(store.assistantName()).isEqualTo("慕馬");
    }
}
