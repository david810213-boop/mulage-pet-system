package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.exception.MemberException;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.PetGroomingNote;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.OperationLogRepository;
import com.petgrooming.pet_system.repository.PetGroomingNoteRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.UserRepository;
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
import java.time.LocalTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 會員匿名化：個資清乾淨、帳務保留；錢沒算清楚前不能做。 */
class MemberPrivacyServiceTest extends IntegrationTestBase {

    @Autowired private MemberPrivacyService memberPrivacyService;
    @Autowired private AppointmentService appointmentService;
    @Autowired private WalletService walletService;
    @Autowired private UserService userService;
    @Autowired private OperationLogService operationLogService;
    @Autowired private UserRepository userRepository;
    @Autowired private PetRepository petRepository;
    @Autowired private PetGroomingNoteRepository petGroomingNoteRepository;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private OperationLogRepository operationLogRepository;
    @Autowired private SignatureRecordService signatureRecordService;
    @Autowired private TestData testData;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private WebApplicationContext context;

    private MockMvc mvc;
    private User member;
    private Pet pet;
    private Long appointmentId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        member = testData.customer();
        member.setPhone("09" + String.format("%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000));
        member.setLineUserId("U" + UUID.randomUUID().toString().replace("-", ""));
        member.setMailingAddress("測試路 1 號");
        member.setAdminNote("備註");
        member = userRepository.save(member);
        pet = petRepository.findById(testData.dog(member).getId()).orElseThrow();
        pet.setOwnerPhone(member.getPhone());
        pet.setChipNumber("900000000000001");
        pet = petRepository.save(pet);
        LocalDate date = testData.openFutureDate();
        appointmentId = appointmentService.book(TestData.bookingRequest(pet.getId(), date, LocalTime.NOON),
                member.getUsername()).getId();
        petGroomingNoteRepository.save(PetGroomingNote.builder().pet(pet).staff(testData.staff())
                .appointmentId(appointmentId).note("家長王先生交代").serviceDate(date).build());
        operationLogService.log(member, "CUSTOMER", "UPDATE_PROFILE", "會員 " + member.getUsername(), "改地址");
    }

    @Test
    void cannotAnonymizeWithOpenAppointmentOrBalance() {
        assertThat(memberPrivacyService.preview(member.getUsername()).blockers())
                .singleElement().asString().contains("未完成的預約");
        assertThatThrownBy(() -> memberPrivacyService.anonymize(member.getUsername(), false))
                .isInstanceOf(MemberException.class).hasMessageContaining("未完成的預約");

        finishAppointment();
        walletService.getWallet(member.getUsername());
        walletService.adjustBalance(member.getUsername(), 100, "測試");
        assertThat(memberPrivacyService.preview(member.getUsername()).blockers())
                .singleElement().asString().contains("儲值金還有餘額");
        assertThat(userRepository.findById(member.getId()).orElseThrow().getPhone()).isEqualTo(member.getPhone());
    }

    @Test
    void clearsPersonalDataButKeepsRecords() {
        finishAppointment();
        memberPrivacyService.anonymize(member.getUsername(), false);

        User after = userRepository.findById(member.getId()).orElseThrow();
        assertThat(after.getUsername()).isEqualTo("anonymized_" + member.getId());
        assertThat(after.getName()).isEqualTo("已匿名會員");
        assertThat(after.isAnonymized()).isTrue();
        assertThat(after.isActiveAccount()).isFalse();
        assertThat(after).extracting(User::getPhone, User::getLineUserId, User::getMailingAddress, User::getAdminNote)
                .containsOnlyNulls();

        Pet petAfter = petRepository.findById(pet.getId()).orElseThrow();
        assertThat(petAfter.getOwnerPhone()).isNull();
        assertThat(petAfter.getChipNumber()).isNull();
        assertThat(petAfter.isDeleted()).isTrue();
        assertThat(petAfter.getBreed()).isEqualTo(pet.getBreed());
        assertThat(petGroomingNoteRepository.findByAppointmentId(appointmentId)).singleElement()
                .satisfies(n -> assertThat(n.getNote()).doesNotContain("王先生"));

        Appointment appointment = appointmentRepository.findById(appointmentId).orElseThrow();
        assertThat(appointment.getContractSignatureImage()).isNull();
        assertThat(signatureRecordService.findByOrder("APPOINTMENT", appointmentId)).isEmpty();
        assertThat(appointment.getContractVersion()).as("契約版本與時間保留").isNotNull();
        assertThat(appointment.getContractAgreedAt()).isNotNull();

        assertThat(operationLogRepository.findByActorUsernameOrderByCreatedAtDesc(member.getUsername())).isEmpty();
        assertThat(operationLogRepository.findByActorUsernameOrderByCreatedAtDesc(after.getUsername())).isNotEmpty()
                .allSatisfy(log -> {
                    assertThat(log.getTargetDesc()).doesNotContain(member.getUsername());
                    assertThat(log.getDetail()).isNull();
                });
        assertThat(userService.searchCustomers("已匿名")).isEmpty();

        assertThat(userService.findOrCreateByLine(member.getLineUserId(), "同一人").getValue())
                .as("同一個 LINE 再登入會是全新會員").isTrue();
        assertThatThrownBy(() -> memberPrivacyService.anonymize(after.getUsername(), false))
                .hasMessageContaining("已經匿名化過");
    }

    @Test
    void signaturesCanBeKept() {
        finishAppointment();
        memberPrivacyService.anonymize(member.getUsername(), true);
        assertThat(appointmentRepository.findById(appointmentId).orElseThrow().getContractSignatureImage())
                .isEqualTo(TestData.SIGNATURE);
        assertThat(signatureRecordService.findByOrder("APPOINTMENT", appointmentId)).hasSize(1);
    }

    @Test
    void onlyAdminWithMatchingNameCanRun() throws Exception {
        finishAppointment();
        String url = "/admin/customers/" + member.getUsername() + "/anonymize";
        mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, testData.staff())))
                .andExpect(redirectedUrl("/dashboard?error=forbidden"));

        User admin = testData.admin();
        mvc.perform(get(url).cookie(WebLogin.cookie(jwtUtils, admin))).andExpect(status().isOk());
        mvc.perform(WebLogin.as(jwtUtils, admin, post(url)).param("confirmName", "別人").param("keepSignatures", "false"))
                .andExpect(flash().attributeExists("errorMsg"));
        assertThat(userRepository.findById(member.getId()).orElseThrow().isAnonymized()).isFalse();

        mvc.perform(WebLogin.as(jwtUtils, admin, post(url)).param("confirmName", member.getName())
                        .param("keepSignatures", "false"))
                .andExpect(redirectedUrl("/admin/customers"))
                .andExpect(flash().attributeExists("successMsg"));
        assertThat(userRepository.findById(member.getId()).orElseThrow().isAnonymized()).isTrue();
        // 匿名化後，會員清單、會員頁、報表仍要能打開
        mvc.perform(get("/admin/customers").cookie(WebLogin.cookie(jwtUtils, admin))).andExpect(status().isOk());
        mvc.perform(get("/admin/customers/anonymized_" + member.getId()).cookie(WebLogin.cookie(jwtUtils, admin)))
                .andExpect(status().isOk());
    }

    private void finishAppointment() {
        Appointment appointment = appointmentRepository.findById(appointmentId).orElseThrow();
        appointment.setStatus(AppointmentStatus.CANCELLED);
        appointmentRepository.save(appointment);
    }
}
