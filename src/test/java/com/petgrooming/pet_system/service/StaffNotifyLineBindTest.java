package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.exception.AuthException;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.support.IntegrationTestBase;
import com.petgrooming.pet_system.support.TestData;
import com.petgrooming.pet_system.support.WebLogin;
import com.petgrooming.pet_system.utils.JwtUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 員工收通知用的 LINE 跟顧客登入用的 LINE 分開：同一個 LINE 可以同時是會員與員工的通知對象。 */
class StaffNotifyLineBindTest extends IntegrationTestBase {

    @Autowired private LineBindService lineBindService;
    @Autowired private UserService userService;
    @Autowired private UserRepository userRepository;
    @Autowired private TestData testData;
    @Autowired private JwtUtils jwtUtils;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private WebApplicationContext context;

    private static String lineId() {
        return "U" + UUID.randomUUID().toString().replace("-", "");
    }

    @Test
    void ownerLineCanBeMemberAndStaffNotifyTarget() throws Exception {
        String line = lineId();
        User member = testData.customer();
        member.setLineUserId(line);
        userRepository.save(member);
        User owner = testData.admin();

        lineBindService.bindByCode(lineBindService.generateCode(owner.getUsername()), line);

        assertThat(userRepository.findById(owner.getId()).orElseThrow().getNotifyLineUserId()).isEqualTo(line);
        assertThat(userRepository.findById(member.getId()).orElseThrow().getLineUserId()).isEqualTo(line);
        // 用這個 LINE 打開會員頁，登入的是會員帳號
        assertThat(userService.findOrCreateByLine(line, "老闆").getKey().getId()).isEqualTo(member.getId());

        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        String page = mvc.perform(get("/account/bind-line").cookie(WebLogin.cookie(jwtUtils, owner)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(page).contains("已綁定").contains("解除綁定");

        mvc.perform(WebLogin.as(jwtUtils, owner, post("/account/bind-line/unbind")))
                .andExpect(status().is3xxRedirection());
        assertThat(userRepository.findById(owner.getId()).orElseThrow().getNotifyLineUserId()).isNull();
        assertThat(userRepository.findById(member.getId()).orElseThrow().getLineUserId()).isEqualTo(line);
    }

    @Test
    void sameLineCannotNotifyTwoStaffAccounts() {
        String line = lineId();
        User first = testData.staff();
        User second = testData.staff();
        lineBindService.bindByCode(lineBindService.generateCode(first.getUsername()), line);

        assertThatThrownBy(() -> lineBindService.bindByCode(lineBindService.generateCode(second.getUsername()), line))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("已經綁定在員工帳號");
    }

    @Test
    void migrationMovesExistingStaffBindingToNotifyLine() throws Exception {
        String line = lineId();
        User staff = testData.staff();
        staff.setLineUserId(line);
        staff.setNotifyLineUserId(null);
        userRepository.save(staff);

        String sql = new String(new ClassPathResource("db/migration/V26__move_staff_line_to_notify_line.sql")
                .getInputStream().readAllBytes(), StandardCharsets.UTF_8)
                .replaceAll("(?m)^--.*$", "").trim();
        jdbcTemplate.update(sql.endsWith(";") ? sql.substring(0, sql.length() - 1) : sql);

        User moved = userRepository.findById(staff.getId()).orElseThrow();
        assertThat(moved.getNotifyLineUserId()).isEqualTo(line);
        assertThat(moved.getLineUserId()).isNull();
    }
}
