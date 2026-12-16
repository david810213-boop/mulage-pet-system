package com.petgrooming.pet_system.service;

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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StoreDataExportTest extends IntegrationTestBase {

    private static final String PASSWORD = "export-test-password";

    @Autowired private WebApplicationContext context;
    @Autowired private AppointmentService appointmentService;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TestData testData;
    @Autowired private JwtUtils jwtUtils;

    private MockMvc mvc;
    private User admin;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        admin = testData.admin();
        admin.setPassword(passwordEncoder.encode(PASSWORD));
        admin = userRepository.save(admin);
    }

    @Test
    void zipContainsAllTablesWithoutSecrets() throws Exception {
        User member = testData.customer();
        Long appointmentId = appointmentService.book(TestData.bookingRequest(testData.dog(member).getId(),
                testData.openFutureDate(), LocalTime.NOON), member.getUsername()).getId();

        Map<String, byte[]> files = unzip(mvc.perform(export(admin, PASSWORD)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());

        assertThat(files).containsKeys("說明.txt", "data/users.csv", "data/pets.csv", "data/appointments.csv",
                "data/wallets.csv", "data/transactions.csv", "data/walk_in_orders.csv", "data/topup_requests.csv");
        assertThat(files.keySet()).noneMatch(name -> name.contains("line_bind_tokens") || name.contains("flyway"));

        String users = text(files, "data/users.csv");
        assertThat(users).contains(member.getUsername()).doesNotContain(admin.getPassword());
        assertThat(users.lines().findFirst().orElseThrow()).contains("username").doesNotContain("password", "switch_pin");

        String image = "images/appointments/" + appointmentId + "-contract_signature_image.png";
        assertThat(text(files, "data/appointments.csv")).contains(image).doesNotContain("data:image/");
        assertThat(files.get(image)).hasSize(900);
    }

    @Test
    void wrongPasswordOrStaffCannotExport() throws Exception {
        mvc.perform(export(admin, "wrong")).andExpect(status().isOk())
                .andExpect(content().string(containsString("密碼不正確")));
        mvc.perform(get("/admin/data-export").cookie(WebLogin.cookie(jwtUtils, admin))).andExpect(status().isOk());
        mvc.perform(export(testData.staff(), PASSWORD)).andExpect(redirectedUrl("/dashboard?error=forbidden"));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder export(User user, String password) {
        return WebLogin.as(jwtUtils, user, post("/admin/data-export")).param("password", password);
    }

    private static String text(Map<String, byte[]> files, String name) {
        return new String(files.get(name), StandardCharsets.UTF_8);
    }

    private static Map<String, byte[]> unzip(byte[] zipBytes) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                files.put(entry.getName(), zip.readAllBytes());
            }
        }
        return files;
    }
}
