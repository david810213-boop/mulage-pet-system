package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.PrepaidLiabilityReport;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.DepositRefundStatus;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.io.ByteArrayInputStream;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 資料庫由所有測試共用，所以總額只比較前後差異，明細只看這個測試建立的會員。 */
class PrepaidLiabilityServiceTest extends IntegrationTestBase {

    @Autowired private PrepaidLiabilityService prepaidLiabilityService;
    @Autowired private AppointmentService appointmentService;
    @Autowired private WalletService walletService;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private TestData testData;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private WebApplicationContext context;

    @Test
    void sumsWalletHeldDepositAndPendingRefund() {
        PrepaidLiabilityReport before = prepaidLiabilityService.build();
        User member = testData.customer();
        walletService.getWallet(member.getUsername());
        walletService.adjustBalance(member.getUsername(), 9000, "測試");
        booking(member, a -> a.setDepositPaid(700));
        booking(member, a -> {
            a.setDepositPaid(500);
            a.setDepositApplied(500);
        });
        booking(member, a -> {
            a.setStatus(AppointmentStatus.CANCELLED);
            a.setDepositPaid(600);
            a.setDepositRefundAmount(300);
            a.setDepositForfeitedAmount(300);
            a.setDepositRefundStatus(DepositRefundStatus.PENDING);
        });

        PrepaidLiabilityReport after = prepaidLiabilityService.build();
        PrepaidLiabilityReport.Row row = after.rows().stream()
                .filter(r -> r.username().equals(member.getUsername())).findFirst().orElseThrow();
        assertThat(row.wallet()).isEqualTo(9000);
        assertThat(row.deposit()).as("已折抵的不算").isEqualTo(700);
        assertThat(row.pendingRefund()).as("沒收的不算").isEqualTo(300);
        assertThat(row.total()).isEqualTo(10_000);
        assertThat(row.overThreshold()).as("剛好達門檻").isTrue();
        assertThat(after.total() - before.total()).isEqualTo(10_000);
        assertThat(after.membersOverThreshold() - before.membersOverThreshold()).isEqualTo(1);
        assertThat(after.amountOverThreshold() - before.amountOverThreshold()).isEqualTo(10_000);
    }

    @Test
    void pageAndExcelAreAdminOnly() throws Exception {
        User member = testData.customer();
        walletService.getWallet(member.getUsername());
        walletService.adjustBalance(member.getUsername(), 1234, "測試");
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        User admin = testData.admin();

        mvc.perform(get("/admin/prepaid-report").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk()).andExpect(content().string(containsString("$1,234")));
        byte[] excel = mvc.perform(get("/admin/prepaid-report/export.xlsx").cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(excel))) {
            assertThat(workbook.getSheet("會員明細").getLastRowNum()).isPositive();
            assertThat(workbook.getSheet("彙總").getRow(5).getCell(0).getStringCellValue()).isEqualTo("未消費總額");
        }
        mvc.perform(get("/admin/prepaid-report").cookie(WebLogin.cookie(jwtUtils, testData.staff())))
                .andExpect(redirectedUrl("/dashboard?error=forbidden"));
    }

    private void booking(User member, java.util.function.Consumer<Appointment> change) {
        Long id = appointmentService.book(TestData.bookingRequest(testData.dog(member).getId(),
                testData.openFutureDate(), LocalTime.NOON), member.getUsername()).getId();
        Appointment appointment = appointmentRepository.findById(id).orElseThrow();
        change.accept(appointment);
        appointmentRepository.save(appointment);
    }
}
