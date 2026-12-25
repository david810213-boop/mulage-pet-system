package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.AppointmentRequest;
import com.petgrooming.pet_system.dto.PetRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 照片能不能公開：毛孩資料先問、簽契約才算數、改成不同意立即生效。 */
class PhotoShareConsentTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private PetService petService;
    @Autowired private AppointmentService appointmentService;
    @Autowired private TestData testData;

    @Test
    void consentCountsOnlyAfterSigningTheContract() throws Exception {
        User owner = testData.customer();
        Long petId = petService.addPet(owner.getUsername(), request(true)).getId();
        assertThat(pet(owner).getPhotoShareConsent()).isTrue();
        assertThat(pet(owner).isPhotoShareAllowed()).isFalse();
        assertThat(staffPage(petId)).contains("照片不可公開（還沒簽契約）");

        book(owner, petId, true, owner);
        assertThat(pet(owner).isPhotoShareAllowed()).isTrue();
        assertThat(staffPage(petId)).contains("照片可公開");

        petService.updatePet(petId, request(false));
        assertThat(pet(owner).isPhotoShareAllowed()).isFalse();
        // 撤回後只在毛孩資料改回同意，要重新簽約才算數
        petService.updatePet(petId, request(true));
        assertThat(pet(owner).isPhotoShareAllowed()).isFalse();
    }

    @Test
    void uncheckedWhenSigningOverridesTheAnswer() {
        User owner = testData.customer();
        Long petId = petService.addPet(owner.getUsername(), request(true)).getId();
        book(owner, petId, false, owner);
        assertThat(pet(owner).getPhotoShareConsent()).isFalse();
        assertThat(pet(owner).isPhotoShareAllowed()).isFalse();
    }

    /** 員工代客預約沒有簽契約，不能改變照片同意；員工只能代為撤回。 */
    @Test
    void staffBookingDoesNotGrantConsentAndStaffCanWithdraw() throws Exception {
        User owner = testData.customer();
        User staff = testData.staff();
        Long petId = petService.addPet(owner.getUsername(), request(null)).getId();
        book(owner, petId, true, staff);
        assertThat(pet(owner).getPhotoShareConsent()).isNull();
        assertThat(pet(owner).isPhotoShareAllowed()).isFalse();

        mvc().perform(WebLogin.as(jwtUtils, staff, post("/admin/pets/" + petId + "/edit")).param("name", "照片")
                .param("breed", "柴犬").param("weight", "9").param("age", "2").param("photoShareConsent", "false"))
                .andExpect(status().is3xxRedirection());
        assertThat(pet(owner).getPhotoShareConsent()).isFalse();
    }

    private void book(User owner, Long petId, boolean consent, User operator) {
        AppointmentRequest req = new AppointmentRequest();
        req.setPetId(petId);
        req.setDate(testData.openFutureDate());
        req.setStartTime(LocalTime.NOON);
        req.setEndTime(LocalTime.of(14, 0));
        req.setSelectedItems(List.of());
        req.setContractSignatureData(TestData.SIGNATURE);
        req.setPhotoShareConsent(consent);
        appointmentService.book(req, owner.getUsername(), true, operator.getUsername());
    }

    private PetResponse pet(User owner) {
        return petService.getMyPets(owner.getUsername()).get(0);
    }

    private String staffPage(Long petId) throws Exception {
        return mvc().perform(WebLogin.as(jwtUtils, testData.staff(), get("/m/pets/" + petId))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private MockMvc mvc() {
        return MockMvcBuilders.webAppContextSetup(context).build();
    }

    private static PetRequest request(Boolean photoShare) {
        PetRequest req = new PetRequest();
        req.setName("照片");
        req.setPetType(PetType.DOG);
        req.setBreed("柴犬");
        req.setWeight(9.0);
        req.setAge(2.0);
        req.setPhotoShareConsent(photoShare);
        return req;
    }
}
