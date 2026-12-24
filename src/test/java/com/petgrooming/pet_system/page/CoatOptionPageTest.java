package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.dto.CoatOption;
import com.petgrooming.pet_system.dto.PetRequest;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.dto.PriceSheetForm;
import com.petgrooming.pet_system.dto.PriceSheetForm.Cell;
import com.petgrooming.pet_system.dto.PriceSheetForm.Row;
import com.petgrooming.pet_system.dto.PriceSheetForm.Service;
import com.petgrooming.pet_system.enums.CoatType;
import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.enums.ServiceKind;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.CoatOptionService;
import com.petgrooming.pet_system.service.PetService;
import com.petgrooming.pet_system.service.PriceSheetService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 毛長選單依品種價目表調整：捲毛犬種是短捲毛、長捲毛；沒有價目表的店家維持原本四種。 */
class CoatOptionPageTest extends IntegrationTestBase {

    private static final String CURLY = "測試捲毛分界犬種";

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private PriceSheetService priceSheetService;
    @Autowired private CoatOptionService coatOptionService;
    @Autowired private PetService petService;

    private MockMvc mvc;
    private Long sheetId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    /** 價目表會影響所有狗的毛長選單，用完要刪掉。 */
    @AfterEach
    void removeSheet() {
        if (sheetId != null) {
            priceSheetService.delete(sheetId);
        }
    }

    @Test
    void storeWithoutPriceSheetKeepsAllCoats() {
        assertThat(coatOptionService.optionsFor("貴賓")).extracting(CoatOption::label)
                .containsExactly("未定義", "短毛", "中長毛", "長毛");
    }

    @Test
    void curlyBreedOnlyOffersShortAndLongCurl() throws Exception {
        createCurlySheet();
        User staff = testData.staff();

        assertThat(coatOptionService.optionsFor(CURLY)).extracting(CoatOption::label)
                .containsExactly("未定義", "短捲毛（3 公分以下）", "長捲毛（超過 3 公分）");
        assertThat(coatOptionService.optionsFor("柴犬")).extracting(CoatOption::label)
                .containsExactly("未定義", "短毛", "長毛");
        assertThat(html(staff, get("/api/pets/coat-options").param("breed", CURLY))).contains("短捲毛（3 公分以下）");
    }

    @Test
    void walkInPageSwitchesCoatAndPrice() throws Exception {
        createCurlySheet();
        User staff = testData.staff();
        User customer = testData.customer();
        PetResponse pet = curlyDog(customer);

        String before = walkInPage(staff, customer, pet);
        assertThat(before).contains("data-coat-pet=\"" + pet.getId() + "\"", "短捲毛（3 公分以下）",
                "測試捲毛洗（捲毛分界 5kg 以下・短捲毛）", "測試捲毛洗（捲毛分界 5kg 以下・長捲毛）");

        mvc.perform(WebLogin.as(jwtUtils, staff, put("/api/admin/pets/" + pet.getId() + "/coat-type"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"coatType\":\"LONG\"}")).andExpect(status().isOk());

        assertThat(walkInPage(staff, customer, pet)).contains("5kg 以下・長捲毛）").doesNotContain("5kg 以下・短捲毛）");
        assertThat(petService.getMyPets(customer.getUsername()).get(0).getCoatTypeLabel()).isEqualTo("長捲毛");
        assertThat(html(staff, get("/m/pets/" + pet.getId()))).contains("長捲毛（超過 3 公分）").doesNotContain("中長毛");
    }

    @Test
    void currentCoatStaysInTheMenu() {
        createCurlySheet();
        User customer = testData.customer();
        PetResponse pet = curlyDog(customer);
        petService.setCoatType(pet.getId(), CoatType.MEDIUM);

        assertThat(petService.getMyPets(customer.getUsername()).get(0).getCoatOptions())
                .extracting(CoatOption::value).contains(CoatType.MEDIUM);
    }

    private void createCurlySheet() {
        sheetId = priceSheetService.create(new PriceSheetForm(PetType.DOG, "捲毛分界", false, List.of(CURLY),
                List.of(new Service("測試捲毛洗", ServiceKind.BATH, CoatType.SHORT, true, true, null),
                        new Service("測試捲毛洗", ServiceKind.BATH, CoatType.LONG, true, true, null)),
                List.of(new Row(5.0, List.of(new Cell(500, null), new Cell(600, null)))), 3, null), "tester").getId();
    }

    private PetResponse curlyDog(User owner) {
        PetRequest req = new PetRequest();
        req.setName("捲捲");
        req.setPetType(PetType.DOG);
        req.setBreed(CURLY);
        req.setWeight(4.0);
        req.setAge(3.0);
        return petService.addPet(owner.getUsername(), req);
    }

    private String walkInPage(User staff, User customer, PetResponse pet) throws Exception {
        return html(staff, get("/m/walk-in/new").param("member", customer.getUsername())
                .param("pet", pet.getName()));
    }

    private String html(User staff, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(WebLogin.as(jwtUtils, staff, request)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
