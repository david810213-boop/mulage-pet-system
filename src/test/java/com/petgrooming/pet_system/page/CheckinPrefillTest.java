package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 預約到店開單：預約時選好的項目要預先勾好（網頁版與手機版）。 */
class CheckinPrefillTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void bookedItemsArePreselected() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        var cat = testData.cat(customer);
        GroomingItem booked = item();
        GroomingItem other = item();
        Appointment appointment = appointmentRepository.save(Appointment.builder()
                .user(customer).petName(cat.getName()).petType("CAT")
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.of(11, 0)).endTime(LocalTime.of(13, 0))
                .selectedItems(new ArrayList<>(List.of(booked)))
                .totalAmount(800).status(AppointmentStatus.CONFIRMED).build());

        for (String url : List.of("/appointments/" + appointment.getId() + "/checkin-order",
                "/m/appointments/" + appointment.getId() + "/checkin")) {
            String html = mvc.perform(WebLogin.as(jwtUtils, staff, get(url)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertThat(checkbox(html, booked)).as(url).contains("checked");
            assertThat(checkbox(html, other)).as(url).doesNotContain("checked");
        }
    }

    /** 這個項目的勾選框標籤。 */
    private static String checkbox(String html, GroomingItem item) {
        var m = Pattern.compile("<input[^>]*name=\"itemCodes\"[^>]*value=\"" + item.getItemCode() + "\"[^>]*>")
                .matcher(html);
        assertThat(m.find()).as("頁面上有 " + item.getItemCode()).isTrue();
        return m.group();
    }

    private GroomingItem item() {
        String code = "P" + UUID.randomUUID().toString().substring(0, 8);
        return groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("預選測試" + code).price(800.0)
                .performanceCategory(PerformanceCategory.OTHER).build());
    }
}
