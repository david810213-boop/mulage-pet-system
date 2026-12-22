package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.FinalCheckRequest;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.SignatureKind;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.SignatureRecord;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.SignatureRecordRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.ContractInfo;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import javax.sql.DataSource;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 簽名留存：記下誰、何時、哪個版本、哪個帳號；存了就改不動，被直接改資料庫也看得出來。 */
class SignatureRecordTest extends IntegrationTestBase {

    @Autowired private AppointmentService appointmentService;
    @Autowired private AppointmentCheckInService appointmentCheckInService;
    @Autowired private SignatureRecordService signatureRecordService;
    @Autowired private SignatureRecordRepository signatureRecordRepository;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private TestData testData;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private WebApplicationContext context;
    @Autowired private DataSource dataSource;

    private User customer;
    private User staff;

    @BeforeEach
    void setUp() {
        customer = testData.customer();
        staff = testData.staff();
    }

    @Test
    void customerBookingRecordsContractSignature() {
        SignatureRecord contract = only(book(false, customer));
        assertThat(contract.getKind()).isEqualTo(SignatureKind.CONTRACT);
        assertThat(contract.getSignerName()).isEqualTo(customer.getName());
        assertThat(contract.getOperatorUsername()).isEqualTo(customer.getUsername());
        assertThat(contract.getDocumentVersion()).isEqualTo(ContractInfo.VERSION);
        assertThat(contract.getDocumentSha256()).hasSize(64);
        assertThat(contract.getSignedAt()).isNotNull();
        assertThat(contract.isIntact()).isTrue();
    }

    @Test
    void staffAssistedBookingHasNoContractSignature() {
        Long id = book(true, staff);
        assertThat(signatureRecordService.findByOrder(SignatureRecord.ORDER_APPOINTMENT, id)).isEmpty();
        Appointment appointment = appointmentRepository.findById(id).orElseThrow();
        assertThat(appointment.getContractSignatureImage()).isNull();
        assertThat(appointment.getContractAgreedAt()).isNull();
    }

    @Test
    void finalCheckAddsSecondRecord() {
        Long id = book(false, customer);
        Appointment appointment = appointmentRepository.findById(id).orElseThrow();
        appointment.setStatus(AppointmentStatus.IN_PROGRESS);
        appointment.setServiceEndedDone(true);
        appointmentRepository.save(appointment);
        FinalCheckRequest req = new FinalCheckRequest();
        req.setNote("狀況良好");
        req.setSignatureData(TestData.SIGNATURE);
        appointmentCheckInService.finalCheck(id, req, staff.getUsername());

        assertThat(records(id)).extracting(SignatureRecord::getKind)
                .containsExactly(SignatureKind.CONTRACT, SignatureKind.FINAL_CHECK);
        SignatureRecord check = records(id).get(1);
        assertThat(check.getOperatorUsername()).isEqualTo(staff.getUsername());
        assertThat(check.isIntact()).isTrue();
    }

    @Test
    void savedRecordCannotBeChangedThroughTheApplication() {
        Long id = book(false, customer);
        SignatureRecord loaded = only(id);
        ReflectionTestUtils.setField(loaded, "signerName", "別人");
        ReflectionTestUtils.setField(loaded, "documentVersion", "1999-01-01");
        signatureRecordRepository.save(loaded);

        assertThat(only(id).getSignerName()).isEqualTo(customer.getName());
        assertThat(only(id).getDocumentVersion()).isEqualTo(ContractInfo.VERSION);
    }

    @Test
    void directDatabaseChangeIsDetected() throws Exception {
        Long id = book(false, customer);
        new JdbcTemplate(dataSource).update(
                "update signature_records set document_version = '1999-01-01' where order_type = 'APPOINTMENT' and order_id = ?", id);
        assertThat(only(id).isIntact()).isFalse();

        var mvc = MockMvcBuilders.webAppContextSetup(context).build();
        mvc.perform(get("/admin/signature-records").param("orderId", id.toString())
                        .cookie(WebLogin.cookie(jwtUtils, testData.admin())))
                .andExpect(status().isOk()).andExpect(content().string(containsString("與存檔時不符")));
        mvc.perform(get("/admin/signature-records").cookie(WebLogin.cookie(jwtUtils, testData.admin())))
                .andExpect(status().isOk());
        mvc.perform(get("/admin/signature-records").cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(redirectedUrl("/dashboard?error=forbidden"));
    }

    /** 模擬功能上線前的資料：拿掉紀錄再補登，補登結果要通過驗證，重跑不重複。 */
    @Test
    void backfillCreatesVerifiableRecordsOnce() {
        Long id = book(false, customer);
        new JdbcTemplate(dataSource).update(
                "delete from signature_records where order_type = 'APPOINTMENT' and order_id = ?", id);
        signatureRecordService.backfillMissing();
        signatureRecordService.backfillMissing();

        SignatureRecord backfilled = only(id);
        assertThat(backfilled.getOperatorUsername()).isNull();
        assertThat(backfilled.getOperatorName()).contains("系統補登");
        assertThat(backfilled.getSignatureImage()).isEqualTo(TestData.SIGNATURE);
        assertThat(backfilled.isIntact()).isTrue();
    }

    private Long book(boolean staffAssisted, User operator) {
        return appointmentService.book(TestData.bookingRequest(testData.dog(customer).getId(),
                testData.openFutureDate(), LocalTime.NOON), customer.getUsername(), staffAssisted,
                operator.getUsername()).getId();
    }

    private List<SignatureRecord> records(Long appointmentId) {
        return signatureRecordService.findByOrder(SignatureRecord.ORDER_APPOINTMENT, appointmentId);
    }

    private SignatureRecord only(Long appointmentId) {
        assertThat(records(appointmentId)).hasSize(1);
        return records(appointmentId).get(0);
    }
}
