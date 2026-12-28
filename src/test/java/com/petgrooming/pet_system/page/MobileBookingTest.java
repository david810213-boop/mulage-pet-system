package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.petgrooming.pet_system.dto.PetRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.PetSearchResponse;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.SignatureRecord;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.service.PetService;
import com.petgrooming.pet_system.service.SignatureRecordService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 手機版代客預約：選會員 → 選毛孩 → 選時段、項目後送出，不簽契約。 */
class MobileBookingTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private PetService petService;
    @Autowired private SignatureRecordService signatureRecordService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void memberPickerLinksToMobileBooking() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();

        String html = html(staff, get("/m/members").param("pick", "book").param("q", customer.getName()));

        String localPart = customer.getUsername().substring(0, customer.getUsername().indexOf('@'));
        assertThat(html).contains("代客預約：選擇會員")
                .contains("/m/appointments/book?forUsername=" + localPart);
    }

    @Test
    void petSearchListsEachPetWithBreedAndOwner() throws Exception {
        User staff = testData.staff();
        User first = testData.customer();
        User second = testData.customer();
        String name = "熊熊" + first.getId();
        PetResponse pomeranian = addDog(first, name, "博美");
        PetResponse poodle = addDog(second, name, "貴賓");
        PetResponse deleted = addDog(second, name + "二", "柴犬");
        petService.deletePet(deleted.getId());

        String html = html(staff, get("/m/members").param("pick", "book").param("q", name));

        assertThat(html).contains(name + "-博美").contains(name + "-貴賓")
                .contains("petId=" + pomeranian.getId()).contains("petId=" + poodle.getId())
                .contains(first.getName()).contains(second.getName())
                .doesNotContain("petId=" + deleted.getId());
        assertThat(petService.searchForStaff(name)).extracting(PetSearchResponse::getDisplayLabel)
                .hasSize(2)
                .anyMatch(label -> label.startsWith(name + "-博美（家長：" + first.getName()));
    }

    private PetResponse addDog(User owner, String name, String breed) {
        PetRequest req = new PetRequest();
        req.setName(name);
        req.setPetType(PetType.DOG);
        req.setBreed(breed);
        req.setWeight(3.0);
        req.setAge(3.0);
        return petService.addPet(owner.getUsername(), req);
    }

    @Test
    void singlePetGoesStraightToForm() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        var cat = testData.cat(customer);

        String html = html(staff, get("/m/appointments/book").param("forUsername", customer.getUsername()));

        assertThat(html).contains("id=\"bookForm\"")
                .contains("name=\"petId\" value=\"" + cat.getId() + "\"")
                .doesNotContain("signPad", "契約");
    }

    @Test
    void severalPetsAskWhichOne() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        var cat = testData.cat(customer);
        var dog = testData.dog(customer);

        String html = html(staff, get("/m/appointments/book").param("forUsername", customer.getUsername()));

        assertThat(html).doesNotContain("id=\"bookForm\"")
                .contains("petId=" + cat.getId())
                .contains("petId=" + dog.getId());
    }

    @Test
    void submitCreatesAppointmentForMember() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        var dog = testData.dog(customer);
        LocalDate date = testData.openFutureDate();

        String location = mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/appointments/book")
                        .param("forUsername", customer.getUsername())
                        .param("petId", dog.getId().toString())
                        .param("date", date.toString())
                        .param("startTime", "12:00")
                        .param("endTime", "14:00")))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();

        assertThat(location).startsWith("/m/appointments/");
        Long id = Long.valueOf(location.substring("/m/appointments/".length()));
        Appointment saved = appointmentRepository.findById(id).orElseThrow();
        assertThat(saved.getUser().getId()).isEqualTo(customer.getId());
        assertThat(saved.getDate()).isEqualTo(date);
        assertThat(saved.getContractAgreedAt()).isNull();
        assertThat(saved.getContractVersion()).isNull();
        assertThat(signatureRecordService.findByOrder(SignatureRecord.ORDER_APPOINTMENT, id)).isEmpty();
    }

    @Test
    void failedSubmitStaysOnFormAndKeepsDate() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        var dog = testData.dog(customer);
        LocalDate date = testData.openFutureDate();

        String html = mvc.perform(WebLogin.as(jwtUtils, staff, post("/m/appointments/book")
                        .param("forUsername", customer.getUsername())
                        .param("petId", dog.getId().toString())
                        .param("date", date.toString())
                        .param("startTime", "03:00")
                        .param("endTime", "04:00")))
                .andExpect(status().isOk())
                .andExpect(view().name("m/book"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("超出營業時間").contains("value=\"" + date + "\"");
        assertThat(appointmentRepository.findAll().stream()
                .anyMatch(a -> a.getUser().getId().equals(customer.getId()))).isFalse();
    }

    @Test
    void desktopStaffBookingNeedsNoContractButMemberStillSigns() throws Exception {
        User staff = testData.staff();
        User customer = testData.customer();
        var dog = testData.dog(customer);

        assertThat(html(staff, get("/appointments/new").param("forUsername", customer.getUsername())))
                .doesNotContain("id=\"signaturePad\"", "contract-loader.js");
        assertThat(html(customer, get("/appointments/new"))).contains("id=\"signaturePad\"", "contract-loader.js");

        LocalDate date = testData.openFutureDate();
        mvc.perform(WebLogin.as(jwtUtils, customer, desktopSubmit(dog.getId(), date)))
                .andExpect(status().isOk())
                .andExpect(view().name("appointments/form"));
        assertThat(bookingsOf(customer)).isEmpty();

        mvc.perform(WebLogin.as(jwtUtils, staff, desktopSubmit(dog.getId(), date)
                        .param("forUsername", customer.getUsername())))
                .andExpect(redirectedUrl("/appointments"));
        assertThat(bookingsOf(customer)).singleElement()
                .satisfies(a -> assertThat(a.getContractAgreedAt()).isNull());
    }

    private List<Appointment> bookingsOf(User customer) {
        return appointmentRepository.findAll().stream()
                .filter(a -> a.getUser().getId().equals(customer.getId())).toList();
    }

    private static MockHttpServletRequestBuilder desktopSubmit(Long petId, LocalDate date) {
        return post("/appointments/submit").param("petId", petId.toString()).param("date", date.toString())
                .param("startTime", "12:00").param("endTime", "14:00");
    }

    private String html(User staff, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(WebLogin.as(jwtUtils, staff, request))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }
}
