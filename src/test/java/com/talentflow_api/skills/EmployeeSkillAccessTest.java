package com.talentflow_api.skills;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.domain.UserRole;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.auth.repository.RoleRepository;
import com.talentflow_api.auth.repository.UserRoleRepository;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.domain.EmployeeType;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.skills.domain.EmployeeSkill;
import com.talentflow_api.skills.domain.Skill;
import com.talentflow_api.skills.domain.SkillProficiencyLevel;
import com.talentflow_api.skills.repository.EmployeeSkillRepository;
import com.talentflow_api.skills.repository.SkillRepository;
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
import org.springframework.test.web.servlet.ResultActions;

/**
 * MySkills endpoints over HTTP on PostgreSQL: the seeded catalog, an employee's own board and review stamp, custom
 * skills, and the role-scoped reads (self, manager of direct reports, training for everyone). Out-of-scope employees
 * are reported as 404 exactly like GET /employees/{id}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmployeeSkillAccessTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final String TAG = "skillit";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EmployeeRepository employees;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private UserRoleRepository userRoles;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private SkillRepository skills;

    @Autowired
    private EmployeeSkillRepository employeeSkills;

    @Autowired
    private JdbcTemplate jdbc;

    private Employee manager;
    private Employee report;
    private Employee stranger;
    private Skill springBoot;
    private Skill angular;

    private Employee employee(String name, Employee boss) {
        Employee e = new Employee();
        e.setPersonReference(TAG + "-" + name + "@example.invalid");
        e.setFullName("Skill " + name);
        e.setEmployeeType(EmployeeType.INTERNAL);
        e.setEmailKlx(TAG + "." + name + "@example.invalid");
        e.setJobTitle("Engineer");
        e.setActive(true);
        e.setManager(boss);
        return employees.save(e);
    }

    private void user(String email, AppRole role) {
        AppUser user = new AppUser();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setEnabled(true);
        users.save(user);
        UserRole assignment = new UserRole();
        assignment.setUser(user);
        assignment.setRole(roles.findByCode(role).orElseThrow());
        assignment.setGrantedAt(Instant.now());
        userRoles.save(assignment);
    }

    private void declare(Employee owner, Skill skill, SkillProficiencyLevel level) {
        EmployeeSkill row = new EmployeeSkill();
        row.setEmployee(owner);
        row.setSkill(skill);
        row.setProficiencyLevel(level);
        employeeSkills.save(row);
    }

    @BeforeEach
    void seed() {
        cleanup();
        manager = employee("manager", null);
        report = employee("report", manager);
        stranger = employee("stranger", null);
        user(manager.getEmailKlx(), AppRole.MANAGER);
        user(report.getEmailKlx(), AppRole.EMPLOYEE);
        user(stranger.getEmailKlx(), AppRole.EMPLOYEE);
        user(TAG + ".training@example.invalid", AppRole.TRAINING);
        springBoot = skills.findByNormalizedName("java spring boot").orElseThrow();
        angular = skills.findByNormalizedName("angular").orElseThrow();
        declare(stranger, springBoot, SkillProficiencyLevel.EXPERT);
    }

    @AfterEach
    void cleanup() {
        jdbc.update(
                "delete from user_roles where user_id in (select id from app_users where email like ?)", TAG + ".%");
        jdbc.update("delete from app_users where email like ?", TAG + ".%");
        jdbc.update("delete from employees where person_reference like ? and manager_id is not null", TAG + "-%");
        jdbc.update("delete from employees where person_reference like ?", TAG + "-%");
        jdbc.update("delete from skills where normalized_name like ?", TAG + "%");
    }

    private String token(String email, AppRole role) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s","role":"%s"}
                                """.formatted(email, PASSWORD, role)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.accessToken");
    }

    private String training() throws Exception {
        return token(TAG + ".training@example.invalid", AppRole.TRAINING);
    }

    private String manager() throws Exception {
        return token(manager.getEmailKlx(), AppRole.MANAGER);
    }

    private String employee() throws Exception {
        return token(report.getEmailKlx(), AppRole.EMPLOYEE);
    }

    private ResultActions saveBoard(String token, String json) throws Exception {
        return mockMvc.perform(put("/api/v1/me/skills")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions skillsOf(UUID id, String token) throws Exception {
        return mockMvc.perform(get("/api/v1/employees/" + id + "/skills").header("Authorization", token));
    }

    @Test
    void catalogIsSeededOrderedAndSearchable() throws Exception {
        String token = employee();
        mockMvc.perform(get("/api/v1/skills/catalog").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(14)))
                .andExpect(jsonPath("$.categories[0].name").value("AI & Machine Learning"));
        mockMvc.perform(get("/api/v1/skills/catalog?q=ANGULAR").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories.length()").value(1))
                .andExpect(jsonPath("$.categories[0].name").value("Frontend Development"))
                .andExpect(jsonPath("$.categories[0].skills[0].name").value("Angular"));
        mockMvc.perform(get("/api/v1/skills/catalog")).andExpect(status().isUnauthorized());
    }

    @Test
    void employeeSavesOwnBoardAndMarksItReviewed() throws Exception {
        String token = employee();
        mockMvc.perform(get("/api/v1/me/skills").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value(report.getId().toString()))
                .andExpect(jsonPath("$.skills.length()").value(0))
                .andExpect(jsonPath("$.skillsReviewedAt").isEmpty());

        saveBoard(token, """
                        {"skills":[{"skillId":"%s","proficiencyLevel":"TRAINING"},
                                   {"skillId":"%s","proficiencyLevel":"MASTER"}]}
                        """.formatted(angular.getId(), springBoot.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills.length()").value(2))
                .andExpect(jsonPath("$.skills[0].skillName").value("Angular"))
                .andExpect(jsonPath("$.skills[0].proficiencyLevel").value("TRAINING"));

        // Moving Angular to PRACTICAL and dropping Spring Boot from the board.
        saveBoard(token, """
                        {"skills":[{"skillId":"%s","proficiencyLevel":"PRACTICAL"}]}
                        """.formatted(angular.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills.length()").value(1))
                .andExpect(jsonPath("$.skills[0].proficiencyLevel").value("PRACTICAL"));

        saveBoard(token, """
                        {"skills":[{"skillId":"%s","proficiencyLevel":"EXPERT"}]}
                        """.formatted(UUID.randomUUID())).andExpect(status().isBadRequest());
        saveBoard(token, """
                        {"skills":[{"skillId":"%s","proficiencyLevel":"GURU"}]}
                        """.formatted(angular.getId())).andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/me/skills/review").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skillsReviewedAt").isNotEmpty())
                .andExpect(jsonPath("$.skills.length()").value(1));
    }

    @Test
    void customSkillsAreTrimmedAndDeduplicated() throws Exception {
        String token = employee();
        UUID categoryId = springBoot.getCategory().getId();
        String first = mockMvc.perform(post("/api/v1/skills/custom")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId":"%s","name":"  %s   Quarkus  "}
                                """.formatted(categoryId, TAG)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(TAG + " Quarkus"))
                .andExpect(jsonPath("$.custom").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        mockMvc.perform(post("/api/v1/skills/custom")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId":"%s","name":"%s QUARKUS"}
                                """.formatted(categoryId, TAG.toUpperCase(java.util.Locale.ROOT))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value((String) JsonPath.read(first, "$.id")));
    }

    @Test
    void managerReadsDirectReportSkillsButNotOtherEmployees() throws Exception {
        declare(report, angular, SkillProficiencyLevel.EXPERT);
        String token = manager();
        skillsOf(report.getId(), token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills[0].skillName").value("Angular"))
                .andExpect(jsonPath("$.skills[0].proficiencyLevel").value("EXPERT"));
        skillsOf(stranger.getId(), token).andExpect(status().isNotFound());
        // Employee 360 carries the same skills.
        mockMvc.perform(get("/api/v1/employees/" + report.getId()).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills[0].name").value("Angular"))
                .andExpect(jsonPath("$.skills[0].proficiencyLevel").value("EXPERT"));
        mockMvc.perform(get("/api/v1/skills/directory?skillId=" + springBoot.getId())
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("TEAM"))
                .andExpect(jsonPath("$.totalEmployees").value(0));
        mockMvc.perform(get("/api/v1/skills/directory?level=EXPERT").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEmployees").value(1))
                .andExpect(jsonPath("$.employees[0].fullName").value("Skill report"));
    }

    @Test
    void trainingReadsEveryoneAndEmployeesCannotUseTheDirectory() throws Exception {
        skillsOf(stranger.getId(), training())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills[0].skillName").value("Java Spring Boot"));
        mockMvc.perform(get("/api/v1/skills/directory?skillId=" + springBoot.getId() + "&q=stranger")
                        .header("Authorization", training()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("ALL"))
                .andExpect(jsonPath("$.totalEmployees").value(1))
                .andExpect(jsonPath("$.employees[0].skills[0].proficiencyLevel").value("EXPERT"));

        String token = employee();
        skillsOf(report.getId(), token).andExpect(status().isOk());
        skillsOf(stranger.getId(), token).andExpect(status().isNotFound());
        skillsOf(manager.getId(), token).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/skills/directory").header("Authorization", token))
                .andExpect(status().isForbidden());
    }
}
