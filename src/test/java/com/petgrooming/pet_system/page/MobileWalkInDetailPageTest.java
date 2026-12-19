package com.petgrooming.pet_system.page;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.enums.PaymentMethod;
import com.petgrooming.pet_system.enums.PerformanceCategory;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.GroomingItemRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.service.WalkInOrderService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 手機版現場單明細：每個流程階段都要打得開。 */
class MobileWalkInDetailPageTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private GroomingItemRepository groomingItemRepository;
    @Autowired private WalkInOrderRepository walkInOrderRepository;
    @Autowired private WalkInOrderService walkInOrderService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void everyStageOpens() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        String dog = testData.dog(member).getName();

        open(staff, order(staff, member.getUsername(), dog, o -> { }));
        open(staff, order(staff, member.getUsername(), dog, o -> o.setServiceEndedDone(true)));
        open(staff, order(staff, member.getUsername(), dog, o -> {
            o.setServiceEndedDone(true);
            o.setFinalCheckDone(true);
        }));
        open(staff, order(staff, member.getUsername(), dog, o -> {
            o.setServiceEndedDone(true);
            o.setFinalCheckDone(true);
            o.setPaymentMethod(PaymentMethod.WIRE_TRANSFER);
        }));
        open(staff, order(staff, member.getUsername(), dog, o -> {
            o.setServiceEndedDone(true);
            o.setFinalCheckDone(true);
            o.setPaid(true);
            o.setPaymentMethod(PaymentMethod.CASH);
            o.setPaymentTime(LocalDateTime.now());
            o.setChargedAmount(800);
        }));
    }

    @Test
    void nonMemberAndUnknownPetOpen() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        open(staff, order(staff, null, "路過的狗", o -> { }));
        open(staff, order(staff, member.getUsername(), "不在檔案裡的毛孩", o -> { }));
    }

    private void open(User staff, Long id) throws Exception {
        mvc.perform(WebLogin.as(jwtUtils, staff, get("/m/walk-in/" + id))).andExpect(status().isOk());
    }

    private Long order(User staff, String memberUsername, String petName, Consumer<WalkInOrder> state) {
        String code = "M" + UUID.randomUUID().toString().substring(0, 8);
        GroomingItem bath = groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("明細測試項目" + code).price(800.0)
                .performanceCategory(PerformanceCategory.OTHER).discountEligible(true).build());
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(bath.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(memberUsername);
        req.setPetName(petName);
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        Long id = walkInOrderService.create(req, staff.getUsername()).getId();
        WalkInOrder order = walkInOrderRepository.findById(id).orElseThrow();
        state.accept(order);
        walkInOrderRepository.save(order);
        return id;
    }
}
