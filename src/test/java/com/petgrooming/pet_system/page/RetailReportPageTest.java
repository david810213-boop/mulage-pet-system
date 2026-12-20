package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.RetailSaleSource;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.RetailProduct;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentItemRepository;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.RetailProductRepository;
import com.petgrooming.pet_system.repository.WalkInOrderItemRepository;
import com.petgrooming.pet_system.service.AppointmentItemService;
import com.petgrooming.pet_system.service.RetailSalesService;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.service.WalkInPaymentService;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 零售報表頁、員工自己的獎金頁、四個結帳頁的銷售美容師選單。 */
class RetailReportPageTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private RetailProductRepository retailProductRepository;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private AppointmentItemRepository appointmentItemRepository;
    @Autowired private WalkInOrderItemRepository walkInOrderItemRepository;
    @Autowired private AppointmentItemService appointmentItemService;
    @Autowired private WalkInOrderService walkInOrderService;
    @Autowired private WalkInPaymentService walkInPaymentService;
    @Autowired private RetailSalesService retailSalesService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void checkoutPagesLetStaffPickSellerPerProduct() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        PetResponse dog = testData.dog(customer);
        RetailProduct oil = product();
        Appointment a = appointment(customer, dog.getName());
        appointmentItemService.addRetailItem(a.getId(), oil.getId(), 2, staff.getUsername());
        Long order = walkIn(staff, customer, oil);

        for (String url : List.of("/payments/checkout/" + a.getId(), "/m/appointments/" + a.getId() + "/checkout",
                "/admin/walk-in-orders/" + order + "/checkout", "/m/walk-in/" + order + "/checkout")) {
            assertThat(html(staff, url)).as(url)
                    .contains("零售商品的銷售美容師")
                    .contains("name=\"sellerProductIds\" value=\"" + oil.getId() + "\"")
                    .contains("name=\"sellerStaffIds\"");
        }

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/walk-in-orders/" + order + "/checkout"))
                        .param("paymentMethod", "CASH")
                        .param("sellerProductIds", String.valueOf(oil.getId()))
                        .param("sellerStaffIds", String.valueOf(staff.getId())))
                .andExpect(status().is3xxRedirection());
        assertThat(walkInOrderItemRepository.findByOrderIdAndRetailProductId(order, oil.getId()))
                .allSatisfy(i -> {
                    assertThat(i.getSoldBy().getId()).isEqualTo(staff.getId());
                    assertThat(i.getRetailUnitCost()).isEqualTo(300);
                    assertThat(i.getRetailPoolRate()).isNotNull();
                });

        mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/appointments/" + a.getId() + "/checkout"))
                        .param("paymentMethod", "CASH")
                        .param("sellerProductIds", String.valueOf(oil.getId()))
                        .param("sellerStaffIds", ""))
                .andExpect(status().is3xxRedirection());
        assertThat(appointmentItemRepository.findByAppointmentIdAndRetailProductId(a.getId(), oil.getId()))
                .allSatisfy(i -> assertThat(i.getSoldBy()).isNull());
    }

    @Test
    void adminReportShowsSalesAndStaffCannotOpenIt() throws Exception {
        User admin = testData.admin();
        User staff = testData.staff();
        RetailProduct oil = product();
        Long order = walkIn(staff, testData.customer(), oil);
        walkInPaymentService.checkout(order, PaymentMethod.CASH, false, staff.getUsername());
        retailSalesService.assignSeller(RetailSaleSource.WALK_IN, order, oil.getId(), staff.getId());

        String page = html(admin, "/admin/retail-report?productId=" + oil.getId());
        assertThat(page).contains("零售報表與銷售獎金").contains(oil.getName()).contains("首次")
                .contains("團體獎金提撥比例").contains("扣除獎金後剩餘毛利").contains("/admin/retail-report/return");

        mvc.perform(get("/admin/retail-report").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().is3xxRedirection());

        assertThat(html(staff, "/admin/performance/my-retail")).contains("我的零售銷售獎金").contains(oil.getName());
        assertThat(html(testData.staff(), "/admin/performance/my-retail")).doesNotContain(oil.getName());
    }

    @Test
    void adminBackfillsSellerAndReturnsItemKeepingFilters() throws Exception {
        User admin = testData.admin();
        User staff = testData.staff();
        RetailProduct oil = product();
        Long order = walkIn(staff, testData.customer(), oil);
        walkInPaymentService.checkout(order, PaymentMethod.CASH, false, staff.getUsername());

        mvc.perform(WebLogin.as(jwtUtils, admin, post("/admin/retail-report/seller"))
                        .param("source", "WALK_IN").param("orderId", String.valueOf(order))
                        .param("productId", String.valueOf(oil.getId())).param("staffId", String.valueOf(staff.getId()))
                        .param("fProduct", String.valueOf(oil.getId())))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/retail-report?productId=" + oil.getId()));
        assertThat(walkInOrderItemRepository.findByOrderIdAndRetailProductId(order, oil.getId()))
                .allSatisfy(i -> assertThat(i.getSoldBy().getId()).isEqualTo(staff.getId()));

        mvc.perform(WebLogin.as(jwtUtils, admin, post("/admin/retail-report/return"))
                        .param("source", "WALK_IN").param("orderId", String.valueOf(order))
                        .param("productId", String.valueOf(oil.getId())).param("quantity", "1")
                        .param("refundMethod", "CASH"))
                .andExpect(status().is3xxRedirection());
        assertThat(walkInOrderItemRepository.findByOrderIdAndRetailProductId(order, oil.getId()))
                .filteredOn(i -> i.isReturned()).hasSize(1);

        mvc.perform(WebLogin.as(jwtUtils, admin, post("/admin/retail-report/pool-rate"))
                        .param("poolRatePercent", "15"))
                .andExpect(status().is3xxRedirection());
        assertThat(retailSalesService.poolRatePercent()).isEqualTo(15);
        retailSalesService.setPoolRatePercent(0, "test");
    }

    private String html(User user, String url) throws Exception {
        return mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, user)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private RetailProduct product() {
        return retailProductRepository.save(RetailProduct.builder()
                .name("報表測試商品" + UUID.randomUUID().toString().substring(0, 8))
                .price(800).unitCost(300).stockQuantity(50).build());
    }

    private Long walkIn(User staff, User member, RetailProduct product) {
        WalkInOrderCreateRequest.RetailItem line = new WalkInOrderCreateRequest.RetailItem();
        line.setRetailProductId(product.getId());
        line.setQuantity(2);
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName("報表測試毛孩");
        req.setItems(new ArrayList<>());
        req.setRetailItems(new ArrayList<>(List.of(line)));
        return walkInOrderService.create(req, staff.getUsername()).getId();
    }

    private Appointment appointment(User customer, String petName) {
        return appointmentRepository.save(Appointment.builder()
                .user(customer).petName(petName).petType("DOG")
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .totalAmount(0).paid(false).status(AppointmentStatus.IN_PROGRESS)
                .serviceEndedDone(true).finalCheckDone(true).build());
    }
}
