package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.dto.AppointmentAdminResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.service.OperationLogService;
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
import org.springframework.web.servlet.ModelAndView;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 預約、交易紀錄預設只看近 30 天，按「全部」才查全部；操作紀錄與慕馬對話紀錄分頁。 */
class ListDefaultRangeAndPagingTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private OperationLogService operationLogService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    @SuppressWarnings("unchecked")
    void appointmentListDefaultsToRecentAndAllShowsHistory() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        String pet = "範圍" + UUID.randomUUID().toString().substring(0, 6);
        Appointment old = appointment(customer, pet, LocalDate.now().minusDays(60));
        Appointment future = appointment(customer, pet, LocalDate.now().plusDays(20));

        ModelAndView byDefault = mvc.perform(get("/appointments").param("keyword", pet)
                        .cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk()).andReturn().getModelAndView();
        List<AppointmentAdminResponse> recent = (List<AppointmentAdminResponse>) byDefault.getModel().get("appointments");
        assertThat(recent).extracting(AppointmentAdminResponse::getId).containsExactly(future.getId());
        assertThat(byDefault.getModel().get("defaultRange")).isEqualTo(true);

        List<AppointmentAdminResponse> all = (List<AppointmentAdminResponse>) mvc.perform(get("/appointments")
                        .param("keyword", pet).param("range", "all")
                        .cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk()).andReturn().getModelAndView().getModel().get("appointments");
        assertThat(all).extracting(AppointmentAdminResponse::getId).contains(old.getId(), future.getId());
    }

    @Test
    void transactionListDefaultsToLast30Days() throws Exception {
        User staff = testData.staff();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Taipei"));

        ModelAndView mv = mvc.perform(get("/payments").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk()).andReturn().getModelAndView();
        assertThat(mv.getModel().get("dateFrom")).isEqualTo(today.minusDays(29));
        assertThat(mv.getModel().get("dateTo")).isEqualTo(today);

        ModelAndView all = mvc.perform(get("/payments").param("range", "all").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk()).andReturn().getModelAndView();
        assertThat(all.getModel().get("dateFrom")).isNull();
    }

    @Test
    void operationLogsArePaged() throws Exception {
        User admin = testData.admin();
        for (int i = 0; i < 55; i++) {
            operationLogService.log(admin, "PAGING_TEST", "TEST", "第 " + i + " 筆", null);
        }

        ModelAndView first = mvc.perform(get("/admin/operation-logs").param("category", "PAGING_TEST")
                        .cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk()).andReturn().getModelAndView();
        assertThat((List<?>) first.getModel().get("logs")).hasSize(50);
        assertThat(first.getModel().get("totalPages")).isEqualTo(2);

        ModelAndView second = mvc.perform(get("/admin/operation-logs").param("category", "PAGING_TEST").param("page", "2")
                        .cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk()).andReturn().getModelAndView();
        assertThat((List<?>) second.getModel().get("logs")).hasSize(5);

        mvc.perform(get("/admin/assistant-logs").param("page", "1").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk());
    }

    private Appointment appointment(User customer, String petName, LocalDate date) {
        return appointmentRepository.save(Appointment.builder()
                .user(customer)
                .petName(petName)
                .petType("DOG")
                .date(date)
                .startTime(LocalTime.NOON)
                .endTime(LocalTime.of(14, 0))
                .totalAmount(0)
                .paid(false)
                .status(AppointmentStatus.CONFIRMED)
                .build());
    }
}
