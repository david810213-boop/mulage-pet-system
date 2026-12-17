package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.AppointmentRequest;
import com.petgrooming.pet_system.dto.ContractDocument;
import com.petgrooming.pet_system.dto.ContractRequest;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.SignatureRecord;
import com.petgrooming.pet_system.model.StoreContract;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.StoreContractRepository;
import com.petgrooming.pet_system.service.AppointmentQueryService;
import com.petgrooming.pet_system.service.AppointmentService;
import com.petgrooming.pet_system.service.ContractService;
import com.petgrooming.pet_system.service.SignatureRecordService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.ContractInfo;
import com.petgrooming.pet_system.utils.JwtUtils;
import com.petgrooming.pet_system.utils.Sha256;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

/** 契約設定：既有店家的契約一字不變；修改後是新的版本，已經簽過的預約看得到當時的全文。 */
class ContractPageTest extends IntegrationTestBase {

    private static final String API = "/api/admin/contracts";
    private static final String BODY = "/liff/contract-body.html";

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ContractService contractService;
    @Autowired private StoreContractRepository repository;
    @Autowired private AppointmentService appointmentService;
    @Autowired private AppointmentQueryService appointmentQueryService;
    @Autowired private SignatureRecordService signatureRecordService;

    private MockMvc mvc;
    private Long originalId;
    private ContractRequest original;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        originalId = repository.findFirstByOrderByIdDesc().orElseThrow().getId();
        original = contractService.form(null);
    }

    /** 其他測試簽的是既有店家的契約，這裡新增的版本要刪掉。 */
    @AfterEach
    void removeNewVersions() {
        repository.findAll().stream().filter(c -> c.getId() > originalId).forEach(repository::delete);
    }

    @Test
    void existingStoreContractIsUnchangedWordForWord() throws Exception {
        for (String version : List.of("2026-10-02", ContractInfo.VERSION)) {
            ContractDocument contract = contractService.find(version).orElseThrow();
            assertThat(contract.html()).isEqualTo(golden(version));
            assertThat(contract.sha256()).isEqualTo(Sha256.hex(golden(version)));
            mvc.perform(get(BODY).param("version", version)).andExpect(status().isOk())
                    .andExpect(content().string(golden(version)));
        }
        assertThat(contractService.findCurrent().orElseThrow().version()).isEqualTo(ContractInfo.VERSION);
        mvc.perform(get(BODY)).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(golden(ContractInfo.VERSION)));
        mvc.perform(get(BODY).param("version", "1999-01-01")).andExpect(status().isNotFound());
        mvc.perform(get("/liff/contract-body-2026-10-02.html")).andExpect(status().isNotFound());
    }

    @Test
    void savingCreatesNewVersionAndSignedBookingsKeepTheirs() throws Exception {
        User admin = testData.admin();
        User customer = testData.customer();
        Long signedBefore = book(customer, null);
        mvc.perform(WebLogin.as(jwtUtils, admin, get("/admin/contract"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"" + original.legalName() + "\"")))
                .andExpect(content().string(containsString("（使用中）")));

        ContractRequest changed = with(original, 300);
        send(admin, API + "/preview", changed).andExpect(status().isOk())
                .andExpect(jsonPath("$.html").value(containsString("每小時新臺幣三百元")));
        assertThat(contractService.findCurrent().orElseThrow().version()).isEqualTo(ContractInfo.VERSION);

        send(admin, API, changed).andExpect(status().isCreated()).andExpect(jsonPath("$.version").isNotEmpty());
        send(admin, API, changed).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("沒有變動")));
        send(admin, API, with(original, 400)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(containsString("-2")));

        ContractDocument current = contractService.findCurrent().orElseThrow();
        Long signedAfter = book(customer, current.version());
        assertThat(record(customer, signedBefore)).containsEntry("contractVersion", ContractInfo.VERSION)
                .containsEntry("currentVersion", current.version()).containsEntry("contractAvailable", true);
        assertThat(record(customer, signedAfter)).containsEntry("contractVersion", current.version());
        SignatureRecord signature = signatureRecordService.findByOrder(SignatureRecord.ORDER_APPOINTMENT, signedAfter).get(0);
        assertThat(signature.getDocumentVersion()).isEqualTo(current.version());
        assertThat(signature.getDocumentSha256()).isEqualTo(current.sha256());
        assertThat(contractService.find(ContractInfo.VERSION).orElseThrow().html()).isEqualTo(golden(ContractInfo.VERSION));
    }

    @Test
    void customerMustReadTheLatestVersion() {
        User customer = testData.customer();
        contractService.save(with(original, 500), "test");

        assertThatThrownBy(() -> book(customer, ContractInfo.VERSION)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("契約內容剛剛更新了");
    }

    @Test
    void onlyAdminCanChangeAndInputIsChecked() throws Exception {
        User staff = testData.staff();
        String page = mvc.perform(WebLogin.as(jwtUtils, staff, get("/admin/contract"))).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(page).doesNotContain("contractForm");
        send(staff, API, with(original, 300)).andExpect(status().isForbidden());

        User admin = testData.admin();
        send(admin, API, with(original, 0)).andExpect(status().isBadRequest());
        String noClinic = objectMapper.writeValueAsString(with(original, 300)).replaceAll("\"clinics\":\\[.*?]", "\"clinics\":[]");
        mvc.perform(WebLogin.as(jwtUtils, admin, post(API)).contentType(MediaType.APPLICATION_JSON).content(noClinic))
                .andExpect(status().isBadRequest());
        assertThat(repository.findFirstByOrderByIdDesc().map(StoreContract::getId)).contains(originalId);
    }

    private ResultActions send(User user, String url, ContractRequest req) throws Exception {
        return mvc.perform(WebLogin.as(jwtUtils, user, post(url)).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)));
    }

    private Map<String, Object> record(User customer, Long appointmentId) {
        return appointmentQueryService.getContractRecord(appointmentId, customer.getUsername());
    }

    private Long book(User customer, String contractVersion) {
        AppointmentRequest req = TestData.bookingRequest(testData.dog(customer).getId(), testData.openFutureDate(),
                LocalTime.NOON);
        req.setContractVersion(contractVersion);
        return appointmentService.book(req, customer.getUsername()).getId();
    }

    private static ContractRequest with(ContractRequest r, int lateFee) {
        return new ContractRequest(r.legalName(), r.taxId(), r.ownerName(), r.phone(), r.email(), r.instagram(), r.lineId(),
                r.businessHours(), r.closedDays(), r.address(), r.publicUrl(), r.court(), r.pickupHours(), lateFee,
                r.cancelFee(), r.cancelFeeCapped(), r.clinics());
    }

    private static String golden(String version) throws IOException {
        return new ClassPathResource("golden/contract/" + version + ".html").getContentAsString(StandardCharsets.UTF_8);
    }
}
