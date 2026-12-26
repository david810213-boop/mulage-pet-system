package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.AppointmentItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 預約結帳頁的權限：編輯項目、開結帳頁與結帳都只限員工。 */
class CheckoutItemPermissionTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private AppointmentItemRepository appointmentItemRepository;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    /** 顧客的 LINE 登入也能呼叫網頁路徑，用 Cookie 或 Bearer 登入都要擋。 */
    @Test
    void customersCannotEditCheckoutItems() throws Exception {
        User customer = testData.customer();
        Appointment own = checkedAppointment(customer);
        String token = jwtUtils.generateToken(customer.getUsername(), customer.getRole().name());

        for (String action : List.of("add-retail-item", "add-grooming-item", "add-custom-item", "remove-item")) {
            String url = "/payments/checkout/" + own.getId() + "/" + action;
            mvc.perform(post(url).header("Authorization", "Bearer " + token)
                            .param("itemId", "1").param("price", "1").param("groomingItemId", "1")
                            .param("retailProductId", "1").param("quantity", "1").param("itemName", "測試"))
                    .andExpect(redirectedUrl("/dashboard?error=forbidden"));
            mvc.perform(WebLogin.as(jwtUtils, customer, post(url))
                            .param("itemId", "1").param("price", "1").param("groomingItemId", "1")
                            .param("retailProductId", "1").param("quantity", "1").param("itemName", "測試"))
                    .andExpect(redirectedUrl("/dashboard?error=forbidden"));
        }
        assertThat(appointmentItemRepository.findByAppointmentId(own.getId())).isEmpty();
    }

    @Test
    void staffCanStillAddAndRemoveItems() throws Exception {
        User staff = testData.staff();
        Appointment appointment = checkedAppointment(testData.customer());
        String base = "/payments/checkout/" + appointment.getId();

        for (String price : List.of("200", "300")) {
            mvc.perform(WebLogin.as(jwtUtils, staff, post(base + "/add-custom-item"))
                            .param("itemName", "厚毛加價").param("price", price))
                    .andExpect(redirectedUrl(base));
        }
        var items = appointmentItemRepository.findByAppointmentId(appointment.getId());
        assertThat(items).extracting(AppointmentItem::getPrice).containsExactlyInAnyOrder(200, 300);

        mvc.perform(WebLogin.as(jwtUtils, staff, post(base + "/remove-item"))
                        .param("itemId", items.get(0).getId().toString()))
                .andExpect(redirectedUrl(base));
        assertThat(appointmentItemRepository.findByAppointmentId(appointment.getId())).hasSize(1);
    }

    @Test
    void onlyStaffOpenTheCheckoutPageAndCheckOut() throws Exception {
        User owner = testData.customer();
        Appointment own = checkedAppointment(owner);
        String url = "/payments/checkout/" + own.getId();

        for (User customer : List.of(owner, testData.customer())) {
            mvc.perform(WebLogin.as(jwtUtils, customer, get(url))).andExpect(redirectedUrl("/dashboard?error=forbidden"));
            mvc.perform(WebLogin.as(jwtUtils, customer, post(url + "/submit")).param("paymentMethod", "CASH"))
                    .andExpect(redirectedUrl("/dashboard?error=forbidden"));
            mvc.perform(post("/api/payments/" + own.getId() + "/checkout")
                            .header("Authorization", "Bearer " + jwtUtils.generateToken(customer.getUsername(), "CUSTOMER"))
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"paymentMethod\":\"CASH\"}"))
                    .andExpect(status().isForbidden());
        }
        assertThat(appointmentRepository.findById(own.getId()).orElseThrow().isPaid()).isFalse();
        mvc.perform(WebLogin.as(jwtUtils, testData.staff(), get(url))).andExpect(status().isOk());
    }

    private Appointment checkedAppointment(User customer) {
        return appointmentRepository.save(Appointment.builder()
                .user(customer).petName(testData.dog(customer).getName()).petType("DOG")
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .totalAmount(0).paid(false).status(AppointmentStatus.IN_PROGRESS)
                .serviceEndedDone(true).finalCheckDone(true).build());
    }
}
