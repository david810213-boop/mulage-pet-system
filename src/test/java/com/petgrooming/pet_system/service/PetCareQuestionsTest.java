package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.PetRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 毛孩的生日、食物過敏與來店餵零食。 */
class PetCareQuestionsTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private PetService petService;
    @Autowired private TestData testData;

    @Test
    void answersAreSavedAndShownToStaff() throws Exception {
        User owner = testData.customer();
        PetRequest req = request();
        req.setBirthday(LocalDate.of(2024, 5, 1));
        req.setFoodAllergy(true);
        req.setFoodAllergyNote("雞肉");
        req.setTreatsAllowed(false);
        PetResponse pet = petService.addPet(owner.getUsername(), req);

        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        User staff = testData.staff();
        for (String page : new String[] {"/m/pets/" + pet.getId(), "/admin/customers/" + owner.getUsername()}) {
            assertThat(mvc.perform(WebLogin.as(jwtUtils, staff, get(page))).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .as(page).contains("食物過敏：雞肉", "不可餵零食");
        }
        assertThat(mvc.perform(WebLogin.as(jwtUtils, staff, get("/m/walk-in/new").param("member", owner.getUsername())
                        .param("pet", pet.getName()))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("食物過敏：雞肉", "不可餵零食");

        // 網頁版編輯頁：「未填寫」送出空字串，不能洗掉原本的答案；改成沒有過敏時說明要清掉
        mvc.perform(WebLogin.as(jwtUtils, staff, post("/admin/pets/" + pet.getId() + "/edit"))
                .param("name", pet.getName()).param("petType", "DOG").param("breed", "柴犬").param("weight", "9").param("age", "2")
                .param("birthday", "").param("foodAllergy", "false").param("foodAllergyNote", "雞肉").param("treatsAllowed", ""))
                .andExpect(status().is3xxRedirection());
        PetResponse saved = petService.getMyPets(owner.getUsername()).get(0);
        assertThat(saved.getBirthday()).isEqualTo(LocalDate.of(2024, 5, 1));
        assertThat(saved.getFoodAllergy()).isFalse();
        assertThat(saved.getFoodAllergyNote()).isNull();
        assertThat(saved.getTreatsAllowed()).isFalse();
    }

    /** 舊資料與沒有這幾題的表單：維持「還沒回答」，不能當成沒有過敏。 */
    @Test
    void unansweredStaysUnknown() {
        User owner = testData.customer();
        petService.addPet(owner.getUsername(), request());
        PetResponse pet = petService.getMyPets(owner.getUsername()).get(0);
        assertThat(pet.getFoodAllergy()).isNull();
        assertThat(pet.getTreatsAllowed()).isNull();
        assertThat(pet.getBirthday()).isNull();
    }

    private static PetRequest request() {
        PetRequest req = new PetRequest();
        req.setName("飲食");
        req.setPetType(PetType.DOG);
        req.setBreed("柴犬");
        req.setWeight(9.0);
        req.setAge(2.0);
        return req;
    }
}
