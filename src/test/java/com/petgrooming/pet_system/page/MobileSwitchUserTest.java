package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.SwitchReminderSettingRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.service.SwitchReminderService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 手機版切換使用者：每個畫面右上角都有目前操作人，用 PIN 碼換人後不換頁。 */
class MobileSwitchUserTest extends IntegrationTestBase {

    private static final String API = "/api/admin/staff-sessions";
    private static final Path MOBILE_TEMPLATES = Path.of("src/main/resources/templates/m");

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private UserRepository userRepository;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private SwitchReminderService switchReminderService;
    @Autowired private SwitchReminderSettingRepository reminderSettingRepository;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @AfterEach
    void resetReminder() {
        reminderSettingRepository.deleteAll();
    }

    @Test
    void adminChoosesHowLongToWaitBeforeAsking() throws Exception {
        User staff = testData.staff();
        User admin = testData.admin();
        assertThat(html(staff, "/m/")).contains("data-idle-minutes=\"5\"");
        assertThat(html(admin, "/m/more")).contains("閒置詢問操作人").contains("1 小時").contains("不詢問");
        assertThat(html(staff, "/m/more")).doesNotContain("閒置詢問操作人");

        mvc.perform(setIdle(admin, "30")).andExpect(redirectedUrl("/m/more"))
                .andExpect(flash().attribute("toast", containsString("30 分鐘")));
        assertThat(html(staff, "/m/")).contains("data-idle-minutes=\"30\"");

        mvc.perform(setIdle(admin, "7")).andExpect(flash().attributeExists("toastError"));
        mvc.perform(setIdle(staff, "0")).andExpect(redirectedUrl("/dashboard?error=forbidden"));
        assertThat(switchReminderService.idleMinutes()).isEqualTo(30);

        mvc.perform(setIdle(admin, "0")).andExpect(redirectedUrl("/m/more"));
        assertThat(html(staff, "/m/")).contains("data-idle-minutes=\"0\"");
        assertThat(reminderSettingRepository.count()).isEqualTo(1);
    }

    @Test
    void currentListsOnlyOthersWithPin() throws Exception {
        User me = withPin(testData.staff());
        User other = withPin(testData.staff());
        User admin = withPin(testData.admin());
        User noPin = testData.staff();

        mvc.perform(WebLogin.as(jwtUtils, me, get(API + "/current")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current.id").value(me.getId()))
                .andExpect(jsonPath("$.current.admin").value(false))
                .andExpect(jsonPath("$.candidates[*].id", hasItem(other.getId().intValue())))
                .andExpect(jsonPath("$.candidates[?(@.id == " + admin.getId() + ")].admin", hasItem(true)))
                .andExpect(jsonPath("$.candidates[*].id", not(hasItem(me.getId().intValue()))))
                .andExpect(jsonPath("$.candidates[*].id", not(hasItem(noPin.getId().intValue()))))
                .andExpect(content().string(not(containsString("switchPin"))));
    }

    @Test
    void correctPinReplacesLoginCookies() throws Exception {
        User me = testData.staff();
        User other = withPin(testData.staff());

        mvc.perform(switchTo(me, other, "0000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("PIN 碼錯誤，請重新輸入"))
                .andExpect(header().doesNotExist("Set-Cookie"));

        List<String> cookies = mvc.perform(switchTo(me, other, "1234"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current.id").value(other.getId()))
                .andReturn().getResponse().getHeaders("Set-Cookie");
        assertThat(cookies).anyMatch(c -> c.startsWith("XSRF-TOKEN="));
        String jwt = cookies.stream().filter(c -> c.startsWith("JWT_TOKEN=")).findFirst().orElseThrow()
                .replaceFirst("JWT_TOKEN=([^;]*).*", "$1");
        assertThat(jwtUtils.parseToken(jwt).getSubject()).isEqualTo(other.getUsername());
    }

    @Test
    void pinAttemptsAreSharedWithWebPage() throws Exception {
        User me = testData.staff();
        User other = withPin(testData.staff());
        for (int i = 0; i < 3; i++) {
            mvc.perform(switchTo(me, other, "0000")).andExpect(status().isBadRequest());
        }
        for (int i = 0; i < 2; i++) {
            mvc.perform(WebLogin.as(jwtUtils, me, post("/auth/switch-user"))
                    .param("targetUserId", other.getId().toString()).param("pin", "0000"));
        }
        mvc.perform(switchTo(me, other, "1234"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    @Test
    void customersAndMissingCsrfAreRejected() throws Exception {
        User other = withPin(testData.staff());
        mvc.perform(switchTo(testData.customer(), other, "1234")).andExpect(status().isForbidden());
        mvc.perform(post(API).cookie(WebLogin.cookie(jwtUtils, testData.staff()))
                        .contentType(MediaType.APPLICATION_JSON).content(body(other, "1234")))
                .andExpect(status().isForbidden());
    }

    @Test
    void everyMobileTemplateHasOperatorChip() throws Exception {
        try (Stream<Path> files = Files.list(MOBILE_TEMPLATES)) {
            List<Path> pages = files.filter(p -> p.toString().endsWith(".html"))
                    .filter(p -> !p.endsWith("login.html")).toList();
            assertThat(pages).isNotEmpty();
            for (Path page : pages) {
                assertThat(Files.readString(page)).as(page.toString())
                        .contains("m/fragments/app :: operator}").contains("m/fragments/app :: switchUser}");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/m/", "/m/appointments", "/m/more", "/m/account", "/m/pets", "/m/members", "/m/walk-in",
        "/m/walk-in/new", "/m/topups", "/m/deposits", "/m/operators", "/m/perf", "/m/supplies", "/m/retail",
        "/m/slots", "/m/transactions"})
    void pagesShowWhoIsOperating(String path) throws Exception {
        User staff = testData.staff();
        assertThat(html(staff, path))
                .contains("data-op-id=\"" + staff.getId() + "\"")
                .contains("目前操作：" + staff.getName())
                .contains("id=\"swSheet\"");
    }

    @Test
    void submitPagesRemindWhoGetsTheRecord() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        PetResponse dog = testData.dog(customer);
        Appointment appointment = appointmentRepository.save(Appointment.builder()
                .user(customer).petName(dog.getName()).petType("DOG")
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .totalAmount(0).paid(false).status(AppointmentStatus.IN_PROGRESS)
                .serviceEndedDone(true).finalCheckDone(true).build());

        assertThat(html(staff, "/m/appointments/" + appointment.getId() + "/checkout"))
                .contains("這筆會記在").contains("不是我");
        assertThat(html(staff, "/m/walk-in/new?guest=1")).contains("這筆會記在").contains("不是我");
        assertThat(html(staff, "/m/appointments/book?forUsername=" + customer.getUsername() + "&petId=" + dog.getId()))
                .contains("這筆會記在").contains("不是我");
    }

    private MockHttpServletRequestBuilder switchTo(User operator, User target, String pin) {
        return WebLogin.as(jwtUtils, operator, post(API))
                .contentType(MediaType.APPLICATION_JSON).content(body(target, pin));
    }

    private MockHttpServletRequestBuilder setIdle(User user, String minutes) {
        return WebLogin.as(jwtUtils, user, post("/m/more/idle-minutes")).param("minutes", minutes);
    }

    private static String body(User target, String pin) {
        return "{\"targetUserId\":" + target.getId() + ",\"pin\":\"" + pin + "\"}";
    }

    private String html(User user, String path) throws Exception {
        return mvc.perform(get(path).cookie(WebLogin.cookie(jwtUtils, user)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private User withPin(User user) {
        user.setSwitchPin(passwordEncoder.encode("1234"));
        return userRepository.save(user);
    }
}
