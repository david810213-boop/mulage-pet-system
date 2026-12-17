package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.BookingPolicyRequest;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.service.AppointmentService;
import com.petgrooming.pet_system.service.BookingPolicyService;
import com.petgrooming.pet_system.support.BookingPolicies;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 「預約與訂金規則」頁、預約頁讀取的規則，以及員工取消與會員頁的未到紀錄。 */
class BookingPolicyPageTest extends IntegrationTestBase {

    private static final String PAGE = "/admin/booking-policy";

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private BookingPolicyService bookingPolicyService;
    @Autowired private AppointmentService appointmentService;
    @Autowired private AppointmentRepository appointmentRepository;

    private MockMvc mvc;
    private User admin;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        admin = testData.admin();
    }

    @AfterEach
    void restore() {
        bookingPolicyService.update(BookingPolicyRequest.from(BookingPolicies.existingStore()), "test");
    }

    @Test
    void adminEditsTheRulesAndCustomersSeeThem() throws Exception {
        mvc.perform(get(PAGE).cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("首次體驗服務的大型犬（23 公斤以上）")));
        mvc.perform(get("/api/appointments/booking-window").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(jsonPath("$.earliestDate").value(LocalDate.now().plusDays(3).toString()))
                .andExpect(jsonPath("$.onlineBookingEnabled").value(true))
                .andExpect(jsonPath("$.weekendPackagesOnly").value(true))
                .andExpect(jsonPath("$.notice.length()").value(3));

        mvc.perform(form().param("onlineMinDaysAhead", "5").param("depositPerPet", "0")
                        .param("depositLargeDogFirstVisit", "0").param("extraNotice", "遲到會取消預約"))
                .andExpect(redirectedUrl(PAGE));

        mvc.perform(get("/api/appointments/booking-window").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(jsonPath("$.earliestDate").value(LocalDate.now().plusDays(5).toString()))
                .andExpect(jsonPath("$.weekendPackagesOnly").value(false))
                .andExpect(jsonPath("$.noticeTitle").value("預約須知"))
                .andExpect(jsonPath("$.notice[2].paragraphs[0]").value("遲到會取消預約"));
    }

    @Test
    void invalidRulesAreRejectedWithoutSaving() throws Exception {
        mvc.perform(form().param("onlineMinDaysAhead", "5").param("depositPerPet", "-1").param("depositLargeDogFirstVisit", "0"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("訂金要在 0 到 100000 之間")));
        mvc.perform(form().param("onlineMinDaysAhead", "").param("depositPerPet", "0").param("depositLargeDogFirstVisit", "0"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("還有欄位沒有填")));
        assertThat(bookingPolicyService.current().getOnlineMinDaysAhead()).isEqualTo(3);
    }

    @Test
    void staffCannotOpenTheSettings() throws Exception {
        User staff = testData.staff();
        mvc.perform(get(PAGE).cookie(WebLogin.cookie(jwtUtils, staff))).andExpect(status().is3xxRedirection());
        mvc.perform(WebLogin.as(jwtUtils, staff, post(PAGE))).andExpect(status().is3xxRedirection());
    }

    @Test
    void staffMarksNoShowWhenCancellingAndClearsItOnTheMemberPage() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        Long id = appointmentService.book(TestData.bookingRequest(testData.dog(customer).getId(), testData.openFutureDate(),
                LocalTime.NOON), customer.getUsername()).getId();
        mvc.perform(get("/m/appointments/" + id).cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk()).andExpect(content().string(not(containsString("name=\"noShow\""))));

        BookingPolicyRequest rules = BookingPolicyRequest.from(BookingPolicies.existingStore());
        rules.setDepositAfterNoShow(500);
        bookingPolicyService.update(rules, "test");
        mvc.perform(get("/m/appointments/" + id).cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(content().string(containsString("name=\"noShow\"")));
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/appointments/" + id + "/cancel")).param("noShow", "true"));
        Appointment cancelled = appointmentRepository.findById(id).orElseThrow();
        assertThat(cancelled.isCancelled()).isTrue();
        assertThat(cancelled.isNoShow()).isTrue();

        String memberPage = "/m/members/" + customer.getUsername();
        mvc.perform(get(memberPage).cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(content().string(containsString("清除未到紀錄")));
        mvc.perform(WebLogin.as(jwtUtils, staff, post(memberPage + "/clear-no-shows")))
                .andExpect(status().is3xxRedirection());
        assertThat(appointmentRepository.findById(id).orElseThrow().isNoShow()).isFalse();
    }

    /** 沒有勾選的選項不會送出；天數與兩種訂金由各測試自己填。 */
    private MockHttpServletRequestBuilder form() {
        return WebLogin.as(jwtUtils, admin, post(PAGE))
                .param("largeCoatedGapMinutes", "0").param("depositLargeDogMinKg", "23").param("depositAfterNoShow", "0")
                .param("depositPaymentHours", "24").param("fullRefundHours", "72").param("partialRefundHours", "24")
                .param("partialRefundPercent", "50").param("maxReschedules", "").param("lateCancelPercent", "0")
                .param("lateCancelHours", "24").param("lateCancelBaseName", "主要服務")
                .param("largeDogFromKg", "16").param("largeCatFromKg", "5.9");
    }
}
