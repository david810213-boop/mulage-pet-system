package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.MemberCardTier;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.Wallet;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.repository.WalletRepository;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.service.WalletService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalDate;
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

/** 四個核對頁都顯示會員等級、總金額與折扣後金額。 */
class CheckSummaryPageTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private WalletRepository walletRepository;
    @Autowired private WalkInOrderService walkInOrderService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void appointmentCheckPagesShowSummary() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        PetResponse dog = testData.dog(customer);
        Appointment a = appointmentRepository.save(Appointment.builder()
                .user(customer).petName(dog.getName()).petType("DOG")
                .date(TestData.uniqueFutureDate()).startTime(LocalTime.NOON).endTime(LocalTime.of(14, 0))
                .totalAmount(0).paid(false).status(AppointmentStatus.IN_PROGRESS)
                .serviceEndedDone(true).finalCheckDone(false).build());

        for (String url : List.of("/appointments/" + a.getId() + "/final-check",
                "/m/appointments/" + a.getId() + "/final-check")) {
            assertThat(html(staff, url)).as(url)
                    .contains("會員等級").contains("無會員卡").contains("總金額").contains("折扣後金額");
        }
    }

    @Test
    void walkInCheckPagesShowMemberTier() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        PetResponse dog = testData.dog(member);
        walletRepository.save(Wallet.builder()
                .user(member).balance(3000).cardTier(MemberCardTier.GOLD)
                .cardActivatedAt(LocalDate.now())
                .cardExpiresAt(WalletService.cardExpiryFrom(LocalDate.now(), 12))
                .build());
        WalkInOrder order = walkIn(staff, member, dog.getName());

        for (String url : List.of("/admin/walk-in-orders/" + order.getId() + "/final-check",
                "/m/walk-in/" + order.getId() + "/final-check")) {
            assertThat(html(staff, url)).as(url)
                    .contains("金卡（儲值金付款享 9 折").contains("總金額").contains("折扣後金額");
        }
    }

    private String html(User staff, String url) throws Exception {
        return mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private WalkInOrder walkIn(User staff, User member, String petName) {
        String code = "S" + UUID.randomUUID().toString().substring(0, 8);
        GroomingItem bath = groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("核對金額測試" + code).price(800.0)
                .performanceCategory(PerformanceCategory.OTHER).discountEligible(true).build());
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(bath.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName(petName);
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        Long id = walkInOrderService.create(req, staff.getUsername()).getId();
        WalkInOrder order = walkInOrderRepository.findById(id).orElseThrow();
        order.setServiceEndedDone(true);
        return walkInOrderRepository.save(order);
    }
}
