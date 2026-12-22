package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.utils.JwtUtils;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 預約列表的查詢用 JOIN FETCH 一次帶出選擇項目，SQL 不加 DISTINCT（原因見 AppointmentRepository）：
 * 一筆預約選了多個項目時，清單裡仍只出現一次，項目也都在。
 */
class AppointmentListFetchTest extends IntegrationTestBase {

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
    void appointmentWithSeveralItemsIsListedOnce() {
        Appointment saved = pendingAppointmentWithItems(3);
        LocalDate date = saved.getDate();

        assertListedOnceWithItems(appointmentRepository.findAllWithUserAndItems(), saved.getId(), 3);
        assertListedOnceWithItems(appointmentRepository.findWithUserAndItemsByDateBetween(date, date), saved.getId(), 3);
        assertListedOnceWithItems(appointmentRepository.findWithUserAndItemsByStatusFrom(
                AppointmentStatus.PENDING_CONFIRM, date), saved.getId(), 3);
        assertThat(appointmentRepository.findWithUserAndItemsById(saved.getId()))
                .hasValueSatisfying(a -> assertThat(a.getSelectedItems()).hasSize(3));
    }

    @Test
    void appointmentListPagesOpen() throws Exception {
        pendingAppointmentWithItems(2);
        User staff = testData.staff();
        Cookie cookie = new Cookie("JWT_TOKEN", jwtUtils.generateToken(staff.getUsername(), staff.getRole().name()));
        mvc.perform(get("/appointments").cookie(cookie)).andExpect(status().isOk());
        mvc.perform(get("/m/appointments").cookie(cookie)).andExpect(status().isOk());
    }

    private void assertListedOnceWithItems(List<Appointment> list, Long id, int items) {
        List<Appointment> matches = list.stream().filter(a -> a.getId().equals(id)).toList();
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).getSelectedItems()).hasSize(items);
    }

    private Appointment pendingAppointmentWithItems(int count) {
        List<GroomingItem> items = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String code = "L" + UUID.randomUUID().toString().substring(0, 8);
            items.add(groomingItemRepository.save(GroomingItem.builder()
                    .itemCode(code).name("列表項目" + code).price(500.0).points(1.0)
                    .performanceCategory(PerformanceCategory.BATH_SMALL).build()));
        }
        return appointmentRepository.save(Appointment.builder()
                .user(testData.customer()).petName("列表毛孩").petType("DOG")
                .date(LocalDate.now().plusDays(3)).startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(12, 0))
                .selectedItems(items).totalAmount(500 * count)
                .status(AppointmentStatus.PENDING_CONFIRM)
                .contractSignatureImage("data:image/png;base64,iVBORw0KGgo=")
                .build());
    }
}
