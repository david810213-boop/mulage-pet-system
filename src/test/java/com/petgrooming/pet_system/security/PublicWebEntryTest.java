package com.petgrooming.pet_system.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;

import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 網頁版不能自己註冊；會員登入網頁版預約時，規則跟 LINE 預約相同，不能當成店員代客。 */
class PublicWebEntryTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private UserRepository userRepository;
    @Autowired private AppointmentRepository appointmentRepository;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void registrationIsClosed() throws Exception {
        String email = "bot-" + System.nanoTime() + "@example.com";

        mvc.perform(get("/auth/register")).andExpect(redirectedUrlPattern("/auth/login*"));
        mvc.perform(post("/auth/register/submit")
                        .param("username", email).param("password", "secret123").param("name", "bot"))
                .andExpect(redirectedUrlPattern("/auth/login*"));

        assertThat(userRepository.existsByUsername(email)).isFalse();
    }

    @Test
    void customerBookingOnTheWebWaitsForStoreConfirmation() throws Exception {
        User customer = testData.customer();

        assertThat(bookedStatus(customer, customer)).isEqualTo(AppointmentStatus.PENDING_CONFIRM);
    }

    @Test
    void staffBookingForMemberIsConfirmedAtOnce() throws Exception {
        assertThat(bookedStatus(testData.staff(), testData.customer())).isEqualTo(AppointmentStatus.CONFIRMED);
    }

    private AppointmentStatus bookedStatus(User operator, User member) throws Exception {
        var cat = testData.cat(member);
        LocalDate date = testData.openFutureDate();
        mvc.perform(WebLogin.as(jwtUtils, operator, post("/appointments/submit")
                .param("forUsername", member.getUsername())
                .param("petId", cat.getId().toString())
                .param("date", date.toString())
                .param("startTime", "12:00")
                .param("endTime", "14:00")
                .param("contractSignatureData", TestData.SIGNATURE)));

        List<Appointment> booked = appointmentRepository.findByUserIdAndDateAndStatusNotOrderByIdAsc(
                member.getId(), date, AppointmentStatus.CANCELLED);
        assertThat(booked).hasSize(1);
        return booked.get(0).getStatus();
    }
}
