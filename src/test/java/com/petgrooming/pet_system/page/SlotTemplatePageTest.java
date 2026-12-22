package com.petgrooming.pet_system.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.petgrooming.pet_system.enums.PetType;
import com.petgrooming.pet_system.model.DefaultSlotCapacityTemplate;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.DefaultSlotCapacityTemplateService;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 預設時段容量範本：整份一次儲存，任何一格不合法就整份不存。 */
class SlotTemplatePageTest extends IntegrationTestBase {

    private static final String SAVE = "/appointments/slots-manage/template";
    private static final String PAGE = "/appointments/slots-manage";

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private DefaultSlotCapacityTemplateService templateService;

    private MockMvc mvc;
    private User staff;
    private List<DefaultSlotCapacityTemplate> original;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        staff = testData.staff();
        original = templateService.listForAdmin();
    }

    /** 範本是全店共用的設定，其他測試的名額依賴原本的內容。 */
    @AfterEach
    void restore() {
        original.forEach(t -> templateService.setCapacity(t.getSlotTime(), t.getCapacity(), t.getAllowedPetType()));
    }

    @Test
    void savesEverySlotAtOnce() throws Exception {
        LocalTime first = original.get(0).getSlotTime();
        LocalTime second = original.get(1).getSlotTime();
        LocalTime third = original.get(2).getSlotTime();
        int firstCapacity = original.get(0).getCapacity() + 3;

        MockHttpServletRequestBuilder request = post(SAVE);
        row(request, 0, first.toString(), String.valueOf(firstCapacity), "CAT");
        row(request, 1, second.toString(), "0", "");
        row(request, 2, third.toString(), String.valueOf(original.get(2).getCapacity()), "DOG");

        mvc.perform(WebLogin.as(jwtUtils, staff, request))
                .andExpect(redirectedUrl(PAGE))
                .andExpect(flash().attributeExists("successMsg"));

        assertThat(templateService.getCapacity(first)).isEqualTo(firstCapacity);
        assertThat(templateService.getAllowedPetType(first)).isEqualTo(PetType.CAT);
        assertThat(templateService.getCapacity(second)).isZero();
        assertThat(templateService.getAllowedPetType(second)).isNull();
        assertThat(templateService.getAllowedPetType(third)).isEqualTo(PetType.DOG);
    }

    @Test
    void invalidRowSavesNothing() throws Exception {
        String first = original.get(0).getSlotTime().toString();
        String changed = String.valueOf(original.get(0).getCapacity() + 3);

        for (String[] bad : List.of(
                new String[] {original.get(1).getSlotTime().toString(), "-1"},
                new String[] {original.get(1).getSlotTime().toString(), ""},
                new String[] {"03:00", "2"})) {
            MockHttpServletRequestBuilder request = post(SAVE);
            row(request, 0, first, changed, "");
            row(request, 1, bad[0], bad[1], "");
            mvc.perform(WebLogin.as(jwtUtils, staff, request))
                    .andExpect(redirectedUrl(PAGE))
                    .andExpect(flash().attributeExists("errorMsg"));
            assertThat(templateService.getCapacity(original.get(0).getSlotTime()))
                    .isEqualTo(original.get(0).getCapacity());
        }
    }

    @Test
    void pageHasOneFormForWholeTemplate() throws Exception {
        String html = mvc.perform(WebLogin.as(jwtUtils, staff, get(PAGE)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        int last = original.size() - 1;
        assertThat(html).containsOnlyOnce("action=\"" + SAVE + "\"")
                .contains("name=\"rows[0].capacity\"", "name=\"rows[" + last + "].allowedPetType\"", "儲存全部範本");
    }

    private static void row(MockHttpServletRequestBuilder request, int index, String time, String capacity, String petType) {
        String prefix = "rows[" + index + "].";
        request.param(prefix + "time", time).param(prefix + "capacity", capacity)
                .param(prefix + "allowedPetType", petType);
    }
}
