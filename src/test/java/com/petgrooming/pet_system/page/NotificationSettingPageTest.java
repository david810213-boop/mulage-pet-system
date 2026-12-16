package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.enums.NotificationRecipientMode;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.model.NotificationSetting;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.NotificationSettingRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 「LINE 通知設定」頁：能顯示與儲存，一般員工不能看也不能改。 */
class NotificationSettingPageTest extends IntegrationTestBase {

    private static final String URL = "/admin/notification-settings";

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private NotificationSettingRepository repository;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        repository.deleteAll();
    }

    @AfterEach
    void resetSettings() {
        repository.deleteAll();
    }

    @Test
    void adminSeesAllNotificationsAndCanSave() throws Exception {
        User admin = testData.admin();
        User staff = testData.staff();
        String html = mvc.perform(WebLogin.as(jwtUtils, admin, get(URL)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        for (NotificationType type : NotificationType.values()) {
            assertThat(html).contains("value=\"" + type.name() + "\"").contains(type.getLabel());
        }
        assertThat(html).contains(staff.getName()).contains("固定開啟").contains("未綁定 LINE");

        mvc.perform(WebLogin.as(jwtUtils, admin, post(URL))
                        .param("rows[0].type", "TOMORROW_REMINDER")
                        .param("rows[1].type", "STAFF_NEW_BOOKING")
                        .param("rows[1].enabled", "true")
                        .param("rows[1].recipientMode", "SELECTED")
                        .param("rows[1].recipientUserIds", admin.getId().toString(), staff.getId().toString()))
                .andExpect(redirectedUrl(URL))
                .andExpect(flash().attribute("successMsg", "已儲存 LINE 通知設定"));

        assertThat(repository.findByType(NotificationType.TOMORROW_REMINDER).orElseThrow().isEnabled()).isFalse();
        NotificationSetting booking = repository.findByType(NotificationType.STAFF_NEW_BOOKING).orElseThrow();
        assertThat(booking.getRecipientMode()).isEqualTo(NotificationRecipientMode.SELECTED);
        assertThat(booking.getRecipientUserIds()).containsExactlyInAnyOrder(admin.getId(), staff.getId());
        mvc.perform(WebLogin.as(jwtUtils, admin, get(URL)))
                .andExpect(content().string(containsString("目前沒有人收得到")));
    }

    @Test
    void invalidTypeIsRejectedWithMessage() throws Exception {
        mvc.perform(WebLogin.as(jwtUtils, testData.admin(), post(URL)).param("rows[0].type", "NOPE"))
                .andExpect(redirectedUrl(URL))
                .andExpect(flash().attributeExists("errorMsg"));
    }

    @Test
    void staffCannotViewOrChange() throws Exception {
        User staff = testData.staff();
        String page = mvc.perform(WebLogin.as(jwtUtils, staff, get(URL))).andReturn().getResponse().getContentAsString();
        assertThat(page).doesNotContain("data-ns-row");

        mvc.perform(WebLogin.as(jwtUtils, staff, post(URL)).param("rows[0].type", "TOMORROW_REMINDER"));
        assertThat(repository.findByType(NotificationType.TOMORROW_REMINDER)).isEmpty();
    }
}
