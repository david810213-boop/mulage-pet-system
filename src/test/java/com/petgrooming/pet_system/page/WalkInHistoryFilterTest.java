package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.dto.WalkInOrderCreateRequest;
import com.petgrooming.pet_system.dto.WalkInOrderResponse;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 現場單交易紀錄：日期快捷、付款狀態、關鍵字篩選。 */
class WalkInHistoryFilterTest extends IntegrationTestBase {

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
    @SuppressWarnings("unchecked")
    void filtersByDateAndKeyword() throws Exception {
        User staff = testData.staff();
        User member = testData.customer();
        String pet = "篩選" + UUID.randomUUID().toString().substring(0, 6);
        Long todayId = walkIn(staff, member, pet);
        Long oldId = walkIn(staff, member, pet);
        WalkInOrder old = walkInOrderRepository.findById(oldId).orElseThrow();
        old.setCreatedAt(old.getCreatedAt().minusDays(40));
        walkInOrderRepository.save(old);

        // 用開單時間的日期，不用台北的「今天」：CI 主機是 UTC，跨日時兩者會差一天
        LocalDate today = walkInOrderRepository.findById(todayId).orElseThrow().getCreatedAt().toLocalDate();
        List<WalkInOrderResponse> todays = (List<WalkInOrderResponse>) mvc.perform(get("/admin/walk-in-orders")
                        .param("dateFrom", today.toString()).param("dateTo", today.toString()).param("q", pet)
                        .cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk())
                .andReturn().getModelAndView().getModel().get("orders");
        assertThat(todays).extracting(WalkInOrderResponse::getId).containsExactly(todayId);

        List<WalkInOrderResponse> all = walkInOrderService.search(null, null, "unpaid", pet);
        assertThat(all).extracting(WalkInOrderResponse::getId).containsExactlyInAnyOrder(todayId, oldId);
        assertThat(walkInOrderService.search(null, null, "paid", pet)).isEmpty();
        assertThat(walkInOrderService.search(null, null, null, "#" + oldId))
                .extracting(WalkInOrderResponse::getId).contains(oldId);

        String html = mvc.perform(get("/admin/walk-in-orders").param("q", "不存在的關鍵字zz")
                        .cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("今天（").contains("近 7 天").contains("沒有符合篩選條件的現場單");
        // 交易紀錄排在「新增現場單」正下方、待補經手人之前；列表套用共用的收合與快捷篩選
        assertThat(html.indexOf("＋ 新增現場單")).isLessThan(html.indexOf("📜 現場單交易紀錄"));
        assertThat(html.indexOf("📜 現場單交易紀錄")).isLessThan(html.indexOf("⏳ 待補經手人"));
        assertThat(html).contains("/js/table-tools.js").contains("data-tt-quick=\"6\"");
    }

    private Long walkIn(User staff, User member, String petName) {
        String code = "F" + UUID.randomUUID().toString().substring(0, 8);
        GroomingItem bath = groomingItemRepository.save(GroomingItem.builder()
                .itemCode(code).name("篩選測試項目" + code).price(500.0)
                .performanceCategory(PerformanceCategory.OTHER).discountEligible(true).build());
        WalkInOrderCreateRequest.Item line = new WalkInOrderCreateRequest.Item();
        line.setItemCode(bath.getItemCode());
        WalkInOrderCreateRequest req = new WalkInOrderCreateRequest();
        req.setMemberUsername(member.getUsername());
        req.setPetName(petName);
        req.setItems(new ArrayList<>(List.of(line)));
        req.setRetailItems(new ArrayList<>());
        return walkInOrderService.create(req, staff.getUsername()).getId();
    }
}
