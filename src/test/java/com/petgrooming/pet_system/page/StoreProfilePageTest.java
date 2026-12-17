package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.StoreInfo;
import com.petgrooming.pet_system.dto.StoreProfileRequest;
import com.petgrooming.pet_system.dto.TimeSlotResponse;
import com.petgrooming.pet_system.enums.LiffPage;
import com.petgrooming.pet_system.enums.StoreImageKind;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.StoreProfile;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.OperationLogRepository;
import com.petgrooming.pet_system.repository.StoreProfileRepository;
import com.petgrooming.pet_system.service.AppointmentQueryService;
import com.petgrooming.pet_system.service.CloudinaryService;
import com.petgrooming.pet_system.service.CloudinaryService.UploadResult;
import com.petgrooming.pet_system.service.DefaultSlotCapacityTemplateService;
import com.petgrooming.pet_system.service.StoreProfileService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 「店家設定」：現有店家的初始內容不變、改了設定各處跟著變、只有管理員能改、檢查輸入內容。 */
class StoreProfilePageTest extends IntegrationTestBase {

    private static final String URL = "/admin/store-profile";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0};

    @MockitoBean private CloudinaryService cloudinaryService;

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private StoreProfileService storeProfileService;
    @Autowired private StoreProfileRepository repository;
    @Autowired private OperationLogRepository operationLogRepository;
    @Autowired private AppointmentQueryService appointmentQueryService;
    @Autowired private DefaultSlotCapacityTemplateService slotTemplateService;

    private MockMvc mvc;
    private StoreProfileRequest original;
    private StoreInfo originalInfo;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        original = storeProfileService.form();
        originalInfo = storeProfileService.current();
    }

    /** 其他測試驗證的是慕沐村現行內容，改過的要還原。 */
    @AfterEach
    void restore() {
        StoreProfile profile = repository.findById(StoreProfile.SINGLE_ID).orElseThrow();
        profile.setLogoUrl(originalInfo.getLogoUrl());
        profile.setIconUrl(originalInfo.getIconUrl());
        profile.setLogoPublicId(null);
        profile.setIconPublicId(null);
        repository.save(profile);
        storeProfileService.update(original, "test");
    }

    @Test
    void existingStoreKeepsItsCurrentSettings() {
        StoreInfo store = storeProfileService.current();

        assertThat(store.isConfigured()).isTrue();
        assertThat(store.getShortName()).isEqualTo("慕沐村");
        assertThat(store.getDisplayName()).isEqualTo("慕沐村 Mulage pet");
        assertThat(store.getOpeningTime()).isEqualTo(LocalTime.of(11, 0));
        assertThat(store.getClosingTime()).isEqualTo(LocalTime.of(19, 0));
        assertThat(store.getLastPickupTime()).isEqualTo(LocalTime.of(19, 30));
        assertThat(store.getContactText()).startsWith("聯繫官方 LINE 客服或致電 ");
        assertThat(store.getLiffIds()).hasSize(LiffPage.values().length);
        assertThat(store.getThemeColor()).isNull();
    }

    @Test
    void publicConfigWorksWithoutLogin() throws Exception {
        mvc.perform(get("/liff/store-config.js"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/javascript"))
                .andExpect(content().string(containsString("window.STORE = Object.freeze({")))
                .andExpect(content().string(containsString("\"shortName\":\"慕沐村\"")))
                .andExpect(content().string(containsString("\"mark\":\"慕\",\"vipLabel\":\"MULAGE VIP\",\"assistantName\":\"慕馬\"")))
                .andExpect(content().string(containsString(
                        "\"booking\":\"" + originalInfo.getLiffIds().get(LiffPage.BOOKING) + "\"")))
                .andExpect(content().string(not(containsString("address"))));
        mvc.perform(get("/pwa/manifest.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("慕沐村 員工"))
                .andExpect(jsonPath("$.theme_color").value("#1f3a30"))
                .andExpect(jsonPath("$.icons[0].src").value("/pwa/icon-192.png"));
    }

    @Test
    void adminChangesSettingsAndPagesFollow() throws Exception {
        User admin = testData.admin();
        mvc.perform(WebLogin.as(jwtUtils, admin, get(URL))).andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"慕沐村\"")))
                .andExpect(content().string(containsString("value=\"11:00\"")));

        mvc.perform(WebLogin.as(jwtUtils, admin, post(URL))
                        .param("shortName", "晴天").param("displayName", "晴天 Sunny <b>").param("legalName", "晴天寵物")
                        .param("englishName", "Sunny").param("phone", "").param("lineOfficialId", "sunny.pet")
                        .param("websiteUrl", "https://sunny.example.com/")
                        .param("openingTime", "10:00").param("closingTime", "18:00").param("lastPickupTime", "18:00")
                        .param("lastBathDropoffTime", "16:30").param("lastHaircutDropoffTime", "")
                        .param("themeColor", "#453024")
                        .param("liffIds[BIND_LINE]", "1234567890-AbCdEfGh").param("liffIds[BOOKING]", ""))
                .andExpect(redirectedUrl(URL))
                .andExpect(flash().attribute("successMsg", "已儲存店家設定"));

        StoreInfo store = storeProfileService.current();
        assertThat(store.getLineOfficialId()).isEqualTo("@sunny.pet");
        assertThat(store.getWebsiteUrl()).isEqualTo("https://sunny.example.com");
        assertThat(store.getContactText()).isEqualTo("聯繫官方 LINE 客服");
        assertThat(store.getLastHaircutDropoffTime()).isNull();
        assertThat(store.getLiffIds()).containsOnlyKeys(LiffPage.BIND_LINE);
        assertThat(operationLogRepository.findAll()).anySatisfy(entry -> {
            assertThat(entry.getAction()).isEqualTo("UPDATE_STORE_PROFILE");
            assertThat(entry.getActorUsername()).isEqualTo(admin.getUsername());
            assertThat(entry.getDetail()).isEqualTo("開始營業：11:00 → 10:00");
        });

        mvc.perform(get("/auth/login"))
                .andExpect(content().string(containsString("<title>登入 | 晴天 Sunny &lt;b&gt;</title>")));
        mvc.perform(WebLogin.as(jwtUtils, admin, get("/admin")))
                .andExpect(content().string(containsString("--brand-deep: #302119")))
                .andExpect(content().string(not(containsString("慕沐村 Mulage"))))
                .andExpect(content().string(containsString("aria-hidden=\"true\">晴</span>")));
        mvc.perform(WebLogin.as(jwtUtils, admin, get("/account/bind-line")))
                .andExpect(content().string(containsString("https://liff.line.me/1234567890-AbCdEfGh")));
        mvc.perform(get("/liff/store-config.js"))
                .andExpect(content().string(containsString("\"lastBathDropoff\":\"16:30\"")))
                .andExpect(content().string(containsString("\"mark\":\"晴\",\"vipLabel\":\"SUNNY VIP\"")));

        assertThat(slotTemplateService.generateStandardSlotTimes()).startsWith(LocalTime.of(10, 0))
                .endsWith(LocalTime.of(17, 30)).hasSize(16);
        List<TimeSlotResponse> slots = appointmentQueryService.getAvailableSlots(testData.openFutureDate());
        assertThat(slots).hasSize(16);
    }

    @Test
    void invalidInputIsRejectedAndKeepsWhatWasTyped() throws Exception {
        User admin = testData.admin();
        mvc.perform(WebLogin.as(jwtUtils, admin, post(URL)).param("shortName", "打到一半").param("displayName", "")
                        .param("legalName", "店").param("openingTime", "10:00").param("closingTime", "18:00")
                        .param("lastPickupTime", "18:00"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("請填寫顯示名稱")))
                .andExpect(content().string(containsString("value=\"打到一半\"")));
        mvc.perform(WebLogin.as(jwtUtils, admin, post(URL)).param("shortName", "店").param("displayName", "店")
                        .param("legalName", "店").param("openingTime", "abc").param("closingTime", "18:00")
                        .param("lastPickupTime", "18:00"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Failed to convert"))));

        assertRejected("30 分鐘", f -> f.setOpeningTime(LocalTime.of(10, 15)));
        assertRejected("打烊時間必須晚於", f -> f.setClosingTime(f.getOpeningTime()));
        assertRejected("最後接回時間必須晚於", f -> f.setLastPickupTime(LocalTime.of(8, 0)));
        assertRejected("主色太淺", f -> f.setThemeColor("#ffe680"));
        assertRejected("格式不正確", f -> f.getLiffIds().put(LiffPage.INDEX, "javascript:alert(1)"));
        assertRejected("數字不一致", f -> f.getLiffIds().put(LiffPage.INDEX, "9999999999-AbCdEfGh"));
        assertRejected("相同的 LIFF ID",
                f -> f.getLiffIds().put(LiffPage.INDEX, f.getLiffIds().get(LiffPage.WALLET)));
        assertThat(storeProfileService.current()).isEqualTo(originalInfo);
    }

    private void assertRejected(String message, Consumer<StoreProfileRequest> edit) {
        StoreProfileRequest form = storeProfileService.form();
        edit.accept(form);
        assertThatThrownBy(() -> storeProfileService.update(form, "test"))
                .isInstanceOf(BusinessException.class).hasMessageContaining(message);
    }

    @Test
    void staffCannotViewOrChange() throws Exception {
        User staff = testData.staff();
        String page = mvc.perform(WebLogin.as(jwtUtils, staff, get(URL))).andReturn().getResponse().getContentAsString();
        assertThat(page).doesNotContain("liffIds[");

        mvc.perform(WebLogin.as(jwtUtils, staff, post(URL)).param("shortName", "改掉").param("displayName", "改掉")
                .param("legalName", "改掉").param("openingTime", "10:00").param("closingTime", "18:00")
                .param("lastPickupTime", "18:00"));
        mvc.perform(multipart(URL + "/images").file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                .param("kind", "LOGO").cookie(WebLogin.cookie(jwtUtils, staff)).header("X-CSRF-Token", WebLogin.CSRF));

        assertThat(storeProfileService.current()).isEqualTo(originalInfo);
        verify(cloudinaryService, never()).upload(any(), anyString());
    }

    @Test
    void logoUploadChecksContentAndRemovesOldImage() throws Exception {
        User admin = testData.admin();
        byte[] svg = "<svg xmlns='http://www.w3.org/2000/svg' onload='alert(1)'/>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> storeProfileService.changeImage(StoreImageKind.LOGO,
                new MockMultipartFile("file", "logo.png", "image/png", svg), "test"))
                .hasMessageContaining("只能上傳 PNG、JPG 或 WebP");
        assertThatThrownBy(() -> storeProfileService.changeImage(StoreImageKind.LOGO,
                new MockMultipartFile("file", "logo.png", "image/png", new byte[2 * 1024 * 1024 + 1]), "test"))
                .hasMessageContaining("2MB");
        verify(cloudinaryService, never()).upload(any(), anyString());

        String base = "https://res.cloudinary.com/demo/image/upload/v1/store/";
        when(cloudinaryService.upload(any(), anyString()))
                .thenReturn(new UploadResult(base + "1.png", "store/1"), new UploadResult(base + "2.png", "store/2"));
        for (int i = 0; i < 2; i++) {
            mvc.perform(multipart(URL + "/images").file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                            .param("kind", "LOGO").cookie(WebLogin.cookie(jwtUtils, admin))
                            .header("X-CSRF-Token", WebLogin.CSRF))
                    .andExpect(redirectedUrl(URL))
                    .andExpect(flash().attribute("successMsg", "已更換Logo"));
        }
        assertThat(storeProfileService.current().getLogoUrl()).isEqualTo(base + "2.png");
        verify(cloudinaryService).deleteQuietly("store/1");
        verify(cloudinaryService, never()).deleteQuietly("store/2");
    }
}
