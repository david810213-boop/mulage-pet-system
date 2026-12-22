package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.service.AppointmentService;
import com.petgrooming.pet_system.service.SlotCapacityService;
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

import java.time.LocalDate;
import java.time.LocalTime;

import static com.petgrooming.pet_system.support.TestData.bookingRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 網頁版預約改期：列表有「改期」按鈕，改期頁依日期列出時段，送出後換到新時段、名額跟著移動。 */
class WebReschedulePageTest extends IntegrationTestBase {

    private static final LocalTime NOON = LocalTime.NOON;

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AppointmentService appointmentService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private SlotCapacityService slotCapacityService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void staffReschedulesFromTheWebList() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        LocalDate date = testData.openFutureDate();
        AppointmentResponse booked = appointmentService.book(
                bookingRequest(testData.dog(customer).getId(), date, NOON), customer.getUsername());

        assertThat(html(staff, "/appointments?dateFrom=" + date + "&dateTo=" + date))
                .contains("/appointments/" + booked.getId() + "/reschedule").contains("改期");

        LocalDate newDate = testData.openFutureDate();
        assertThat(html(staff, "/appointments/" + booked.getId() + "/reschedule?date=" + newDate))
                .contains("預約改期").contains(newDate + " 可選時段").contains("value=\"12:00\"");

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/appointments/" + booked.getId() + "/reschedule"))
                        .param("date", newDate.toString())
                        .param("startTime", "12:00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/appointments"));

        Appointment moved = appointmentRepository.findById(booked.getId()).orElseThrow();
        assertThat(moved.getDate()).isEqualTo(newDate);
        assertThat(moved.getStartTime()).isEqualTo(NOON);
        assertThat(slotCapacityService.bookedCount(date, NOON)).isZero();
        assertThat(slotCapacityService.bookedCount(newDate, NOON)).isEqualTo(1);
    }

    @Test
    void failedRescheduleStaysOnThePageWithTheReason() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        LocalDate date = testData.openFutureDate();
        AppointmentResponse booked = appointmentService.book(
                bookingRequest(testData.dog(customer).getId(), date, NOON), customer.getUsername());

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/appointments/" + booked.getId() + "/reschedule"))
                        .param("date", date.toString())
                        .param("startTime", "12:00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/appointments/" + booked.getId() + "/reschedule?date=" + date));

        assertThat(appointmentRepository.findById(booked.getId()).orElseThrow().getDate()).isEqualTo(date);
    }

    private String html(User staff, String url) throws Exception {
        return mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }
}
