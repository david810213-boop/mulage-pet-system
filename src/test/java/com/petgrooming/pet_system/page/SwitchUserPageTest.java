package com.petgrooming.pet_system.page;

import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 切換使用者：管理員設定 PIN 碼後也要出現在可切換名單。 */
class SwitchUserPageTest extends IntegrationTestBase {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private TestData testData;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    @SuppressWarnings("unchecked")
    void adminWithPinIsListed() throws Exception {
        User staff = withPin(testData.staff());
        User admin = withPin(testData.admin());
        User noPin = testData.admin();

        List<User> switchable = (List<User>) mvc.perform(get("/auth/switch-user")
                        .cookie(WebLogin.cookie(jwtUtils, staff)))
                .andExpect(status().isOk())
                .andReturn().getModelAndView().getModel().get("switchable");

        assertThat(switchable).extracting(User::getId)
                .contains(staff.getId(), admin.getId())
                .doesNotContain(noPin.getId());
    }

    private User withPin(User user) {
        user.setSwitchPin(passwordEncoder.encode("1234"));
        return userRepository.save(user);
    }
}
