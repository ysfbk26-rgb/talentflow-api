package com.talentflow_api.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.domain.UserRole;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.auth.repository.RoleRepository;
import com.talentflow_api.auth.repository.UserRoleRepository;
import com.talentflow_api.common.security.AppRole;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityFoundationTest {

    private static final String EMAIL = "security.it@example.invalid";
    private static final String PASSWORD = "correct-horse-battery";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID userId;

    @BeforeEach
    void createUser() {
        AppUser user = new AppUser();
        user.setEmail(EMAIL);
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setEnabled(true);
        appUserRepository.save(user);
        userId = user.getId();
        UserRole assignment = new UserRole();
        assignment.setUser(user);
        assignment.setRole(roleRepository.findByCode(AppRole.TRAINING).orElseThrow());
        assignment.setGrantedAt(Instant.now());
        userRoleRepository.save(assignment);
    }

    @AfterEach
    void deleteUser() {
        jdbc.update("DELETE FROM user_roles WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM app_users WHERE id = ?", userId);
    }

    @Test
    void loginIssuesASingleRoleTokenAndMethodSecurityHonorsIt() throws Exception {
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s","role":"TRAINING"}
                                """.formatted(EMAIL, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("TRAINING"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn();

        String token = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
        assertThat(token).isNotBlank();

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.role").value("TRAINING"));

        mockMvc.perform(get("/api/v1/probes/training").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthorized"));

        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void rejectsARoleThatIsNotAssigned() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s","role":"FINANCE"}
                                """.formatted(EMAIL, PASSWORD)))
                .andExpect(status().isForbidden())
                .andReturn();

        String code = JsonPath.read(result.getResponse().getContentAsString(), "$.code");
        assertThat(code).isEqualTo("role-not-assigned");
        assertThat(result.getResponse().getContentType()).contains("application/problem+json");
    }
}
