package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.model.GroomingItem;
import com.petgrooming.pet_system.model.OperationLog;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 操作紀錄的「代客預約」：記下會員、毛孩、時段、項目，篩選也包含之前記成「建立預約」的代客紀錄。 */
class StaffBookingLogTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private OperationLogService operationLogService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void staffBookingsHaveTheirOwnFilter() throws Exception {
        User staff = testData.staff();
        String tag = UUID.randomUUID().toString().substring(0, 6);
        AppointmentResponse res = new AppointmentResponse();
        res.setAppointmentCode("AP-" + tag);
        res.setPetName("代客毛孩" + tag);
        res.setDate(LocalDate.of(2027, 1, 7));
        res.setStartTime(LocalTime.of(14, 0));
        res.setEndTime(LocalTime.of(16, 0));
        res.setSelectedItems(List.of(GroomingItem.builder().name("精緻洗" + tag).build()));
        res.setStatusLabel("已確認");

        operationLogService.logStaffBooking(staff, res, "王小明" + tag, "手機版");
        operationLogService.log(staff, "APPOINTMENT", "BOOK", "預約 AP-OLD" + tag, "代客建立（舊格式" + tag + "）：妞妞");
        operationLogService.log(testData.customer(), "APPOINTMENT", "BOOK", "預約 AP-SELF" + tag, "顧客自己預約" + tag);

        List<OperationLog> logs = operationLogService.getPage(OperationLogService.STAFF_BOOK, 0, 200).getContent();
        assertThat(logs).anySatisfy(l -> {
            assertThat(l.getActionLabel()).isEqualTo("代客預約");
            assertThat(l.getTargetDesc()).isEqualTo("預約 AP-" + tag);
            assertThat(l.getDetail()).contains("王小明" + tag).contains("代客毛孩" + tag)
                    .contains("2027/01/07").contains("14:00–16:00").contains("精緻洗" + tag).contains("已確認")
                    .contains("手機版");
        });
        assertThat(logs).anyMatch(l -> l.getTargetDesc().equals("預約 AP-OLD" + tag));
        assertThat(logs).noneMatch(l -> l.getTargetDesc().equals("預約 AP-SELF" + tag));

        String page = mvc.perform(get("/admin/operation-logs?category=STAFF_BOOK")
                        .cookie(WebLogin.cookie(jwtUtils, testData.admin())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(page).contains("代客預約").contains("王小明" + tag).doesNotContain("顧客自己預約" + tag);
    }
}
