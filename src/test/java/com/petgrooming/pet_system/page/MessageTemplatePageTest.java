package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.MessageTemplateView;
import com.petgrooming.pet_system.dto.StoreProfileRequest;
import com.petgrooming.pet_system.enums.MessageVariable;
import com.petgrooming.pet_system.enums.NotificationType;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.OperationLog;
import com.petgrooming.pet_system.model.StoreProfile;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.MessageTemplateRepository;
import com.petgrooming.pet_system.repository.OperationLogRepository;
import com.petgrooming.pet_system.repository.StoreProfileRepository;
import com.petgrooming.pet_system.service.MessageTemplateService;
import com.petgrooming.pet_system.service.StoreProfileService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 「通知文案」：現有店家的內容不變、改了之後訊息跟著變、只有管理員能改、檢查變數。 */
class MessageTemplatePageTest extends IntegrationTestBase {

    private static final String URL = "/admin/message-templates";
    private static final Map<MessageVariable, String> VALUES = Map.of(
            MessageVariable.PET_NAME, "豆豆", MessageVariable.DATE, "6/1", MessageVariable.TIME, "12:00");

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private MessageTemplateService service;
    @Autowired private MessageTemplateRepository repository;
    @Autowired private StoreProfileService storeProfileService;
    @Autowired private StoreProfileRepository storeProfileRepository;
    @Autowired private OperationLogRepository operationLogRepository;

    private MockMvc mvc;
    private List<MessageTemplateView> original;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        original = service.templates();
    }

    /** 訊息對照測試驗證的是慕沐村現行內容，改過的要還原。 */
    @AfterEach
    void restore() {
        original.forEach(t -> service.update(t.type(), t.body(), "test"));
    }

    @Test
    void existingStoreKeepsItsOwnRulesOnly() {
        assertThat(storeProfileRepository.findById(StoreProfile.SINGLE_ID).orElseThrow().isLegacyStore()).isTrue();
        assertThat(original).hasSize(8);
        assertThat(original.stream().filter(MessageTemplateView::customized).map(MessageTemplateView::type))
                .containsExactly(NotificationType.BOOKING_CONFIRMED, NotificationType.TOMORROW_REMINDER);
        assertThat(original).allSatisfy(t -> {
            assertThat(t.preview().problem()).isNull();
            assertThat(t.preview().text()).startsWith("【慕沐村 Mulage pet】").doesNotContain("{", "}");
        });
    }

    @Test
    void adminEditsTextAndNextMessageUsesIt() throws Exception {
        User admin = testData.admin();
        mvc.perform(WebLogin.as(jwtUtils, admin, get(URL).param("type", "TOMORROW_REMINDER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("請勿停放於「車道出入口」")))
                .andExpect(content().string(containsString("data-mt-insert=\"{petName}\"")));

        save(admin, "RESCHEDULED", "【{storeName}】\r\n{petName} 改到 {date} {time} <b>\r\n地址：{address}\r\n")
                .andExpect(redirectedUrl(URL + "?type=RESCHEDULED"))
                .andExpect(flash().attribute("successMsg", "已儲存「預約改期」的文案"));

        assertThat(service.render(NotificationType.RESCHEDULED, VALUES))
                .isEqualTo("【慕沐村 Mulage pet】\n豆豆 改到 6/1 12:00 <b>\n地址："
                        + storeProfileService.current().getAddress());
        mvc.perform(WebLogin.as(jwtUtils, admin, get(URL)))
                .andExpect(content().string(containsString("{time} &lt;b&gt;")))
                .andExpect(content().string(not(containsString("{time} <b>"))));
        assertThat(operationLogRepository.findAll().stream()
                .filter(entry -> "通知文案：預約改期".equals(entry.getTargetDesc()))
                .filter(entry -> admin.getUsername().equals(entry.getActorUsername()))
                .map(OperationLog::getDetail))
                .hasSize(2).anySatisfy(detail -> assertThat(detail).startsWith("改前：").contains("已付的訂金將保留"))
                .anySatisfy(detail -> assertThat(detail).startsWith("改後：").contains("改到 {date}"));
    }

    @Test
    void systemDefaultIsNotStoredAndLongTextIsFullyLogged() {
        NotificationType type = NotificationType.BOOKING_CONFIRMED;
        String defaultBody = original.stream().filter(t -> t.type() == type).findFirst().orElseThrow().defaultBody();

        List<String> log = service.update(type, defaultBody, "test");

        assertThat(repository.findByType(type)).isEmpty();
        assertThat(log).hasSize(3).allSatisfy(part -> assertThat(part.length()).isLessThanOrEqualTo(500));
        assertThat(log.get(1)).startsWith("改前（續）：");
        assertThat(service.update(type, defaultBody, "test")).isEmpty();
    }

    @Test
    void invalidTextIsRejectedAndKeepsWhatWasTyped() throws Exception {
        User admin = testData.admin();
        save(admin, "RESCHEDULED", "打到一半 {petname}")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("不能使用 {petname}")))
                .andExpect(content().string(containsString(">打到一半 {petname}</textarea>")));

        assertRejected(NotificationType.DEPOSIT_REQUESTED, "{petName} 請付 {depositAmount}", "少了 {depositDue}（付款期限）");
        assertRejected(NotificationType.DEPOSIT_REJECTED, "{petName} 未通過", "不能使用 {petName}");
        assertRejected(NotificationType.RESCHEDULED, " \r\n ", "請填寫通知內容");
        assertRejected(NotificationType.RESCHEDULED, "字".repeat(2001), "最多 2000 個字");
        assertRejected(NotificationType.STAFF_NEW_BOOKING, "新預約", "沒有可編輯的文案");
        assertThat(service.templates()).isEqualTo(original);
    }

    @Test
    void previewUsesSampleContentWithoutSaving() throws Exception {
        User admin = testData.admin();
        preview(admin, "SERVICE_COMPLETED", "{petName}請於 {pickupDeadline}接回")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("豆豆請於 2 小時內接回"))
                .andExpect(jsonPath("$.problem").value(nullValue()));
        preview(admin, "SERVICE_COMPLETED", "{depositDue}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.problem").value(containsString("不能使用 {depositDue}")));
        assertThat(service.templates()).isEqualTo(original);
    }

    @Test
    void pickupHoursFollowStoreProfile() {
        StoreProfileRequest before = storeProfileService.form();
        assertThat(before.getPickupHours()).isEqualTo(2);
        StoreProfileRequest changed = storeProfileService.form();
        changed.setPickupHours(1);
        try {
            assertThat(storeProfileService.update(changed, "test")).containsExactly("完成後幾小時內接回：2 → 1");
            assertThat(service.render(NotificationType.BOOKING_CONFIRMED, VALUES)).contains("美容完成後請於 1 小時內接回");
        } finally {
            storeProfileService.update(before, "test");
        }
    }

    @Test
    void staffCannotViewOrChange() throws Exception {
        User staff = testData.staff();
        String page = mvc.perform(WebLogin.as(jwtUtils, staff, get(URL))).andReturn().getResponse().getContentAsString();
        assertThat(page).doesNotContain("data-mt-form");

        save(staff, "RESCHEDULED", "改掉");
        preview(staff, "RESCHEDULED", "改掉").andExpect(status().isForbidden());
        assertThat(service.templates()).isEqualTo(original);
    }

    private ResultActions save(User user, String type, String body) throws Exception {
        return mvc.perform(WebLogin.as(jwtUtils, user, post(URL)).param("type", type).param("body", body));
    }

    private ResultActions preview(User user, String type, String body)
            throws Exception {
        return mvc.perform(WebLogin.as(jwtUtils, user, post("/api/admin/message-templates/" + type + "/preview"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"" + body + "\"}"));
    }

    private void assertRejected(NotificationType type, String body, String message) {
        assertThatThrownBy(() -> service.update(type, body, "test"))
                .isInstanceOf(BusinessException.class).hasMessageContaining(message);
    }
}
