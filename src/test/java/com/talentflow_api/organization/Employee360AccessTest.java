package com.talentflow_api.organization;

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
import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.catalogue.repository.LearningProviderRepository;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.imports.domain.ActivityOrigin;
import com.talentflow_api.imports.domain.LearningActivity;
import com.talentflow_api.imports.repository.LearningActivityRepository;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.domain.EmployeeType;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.requests.domain.RequestState;
import com.talentflow_api.requests.domain.TrainingRequest;
import com.talentflow_api.requests.repository.TrainingRequestRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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

/**
 * Employee 360 endpoints over HTTP on PostgreSQL: GET /employees/{id}/activities and the employeeId filter on
 * GET /requests. Out-of-scope employees are reported as 404 exactly like GET /employees/{id}, so identifiers cannot be
 * probed.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Employee360AccessTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final String TAG = "e360it";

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
    private LearningProviderRepository providers;

    @Autowired
    private CourseRepository courses;

    @Autowired
    private LearningActivityRepository activities;

    @Autowired
    private TrainingRequestRepository requests;

    @Autowired
    private JdbcTemplate jdbc;

    private Employee manager;
    private Employee report;
    private Employee stranger;

    private Employee employee(String name, Employee boss) {
        Employee e = new Employee();
        e.setPersonReference(TAG + "-" + name + "@example.invalid");
        e.setFullName("E360 " + name);
        e.setEmployeeType(EmployeeType.INTERNAL);
        e.setEmailKlx(TAG + "." + name + "@example.invalid");
        e.setActive(true);
        e.setManager(boss);
        return employees.save(e);
    }

    private void user(Employee employee, AppRole role) {
        AppUser user = new AppUser();
        user.setEmail(employee.getEmailKlx());
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setEnabled(true);
        users.save(user);
        grant(user, role);
    }

    private void grant(AppUser user, AppRole role) {
        UserRole assignment = new UserRole();
        assignment.setUser(user);
        assignment.setRole(roles.findByCode(role).orElseThrow());
        assignment.setGrantedAt(Instant.now());
        userRoles.save(assignment);
    }

    private LearningActivity activity(
            Employee owner, String key, Course course, String name, boolean completed, String progress, Instant at) {
        LearningActivity a = new LearningActivity();
        a.setProvider(providers.findByCode(ProviderCode.LINKEDIN).orElseThrow());
        a.setActivityOrigin(ActivityOrigin.PROVIDER_EXTRACT);
        a.setSourceNaturalKey(TAG + "-" + key);
        a.setEmployee(owner);
        a.setCourse(course);
        a.setContentName(name);
        a.setCompleted(completed);
        a.setProgressPercent(new BigDecimal(progress));
        a.setCompletionAt(at);
        a.setSpentHours(new BigDecimal("0"));
        return activities.save(a);
    }

    private TrainingRequest request(Employee owner, String code, Course course, String cost) {
        TrainingRequest r = new TrainingRequest();
        r.setRequestCode(code);
        r.setEmployee(owner);
        r.setCourse(course);
        r.setRequestDate(LocalDate.of(2026, 11, 20));
        r.setCostEur(new BigDecimal(cost));
        r.setCurrency("EUR");
        r.setJustification("Employee 360 test");
        r.setState(RequestState.PENDING);
        return requests.save(r);
    }

    @BeforeEach
    void seed() {
        cleanup();
        manager = employee("manager", null);
        report = employee("report", manager);
        stranger = employee("stranger", null);
        user(employees.findById(manager.getId()).orElseThrow(), AppRole.MANAGER);
        user(report, AppRole.EMPLOYEE);
        AppUser training = new AppUser();
        training.setEmail(TAG + ".training@example.invalid");
        training.setPasswordHash(passwordEncoder.encode(PASSWORD));
        training.setEnabled(true);
        users.save(training);
        grant(training, AppRole.TRAINING);

        LearningProvider linkedin = providers.findByCode(ProviderCode.LINKEDIN).orElseThrow();
        Course course = new Course();
        course.setCourseCode("E360-C1");
        course.setProvider(linkedin);
        course.setProviderContentId(TAG + "-content-1");
        course.setTitle("Secure Coding Basics");
        course.setCategory("Security");
        course.setCostEur(new BigDecimal("100"));
        course.setActive(true);
        course.setExternalUrl("https://example.invalid/e360");
        courses.save(course);

        activity(report, "done", course, "Secure Coding Basics", true, "100", Instant.parse("2026-10-05T10:00:00Z"));
        activity(report, "wip", null, "Angular Signals", false, "40", null);
        activity(report, "new", null, "Kotlin Intro", false, "0", null);
        activity(stranger, "other", null, "Not yours", true, "100", Instant.parse("2026-09-01T10:00:00Z"));
        request(report, "E360-R1", course, "100");
        request(stranger, "E360-R2", course, "100");
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from training_requests where request_code like 'E360-%'");
        jdbc.update("delete from learning_activities where source_natural_key like '" + TAG + "-%'");
        jdbc.update("delete from courses where course_code like 'E360-%'");
        jdbc.update(
                "delete from user_roles where user_id in (select id from app_users where email like '" + TAG + ".%')");
        jdbc.update("delete from app_users where email like '" + TAG + ".%'");
        jdbc.update("delete from employees where person_reference like '" + TAG + "-%' and manager_id is not null");
        jdbc.update("delete from employees where person_reference like '" + TAG + "-%'");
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

    private org.springframework.test.web.servlet.ResultActions activitiesOf(UUID id, String token, String query)
            throws Exception {
        return mockMvc.perform(
                get("/api/v1/employees/" + id + "/activities" + query).header("Authorization", token));
    }

    private org.springframework.test.web.servlet.ResultActions requestsFor(UUID id, String token) throws Exception {
        return mockMvc.perform(get("/api/v1/requests?employeeId=" + id).header("Authorization", token));
    }

    @Test
    void trainingReadsAnyEmployeesActivitiesNewestCompletionFirst() throws Exception {
        activitiesOf(report.getId(), training(), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.content[0].courseCode").value("E360-C1"))
                .andExpect(jsonPath("$.content[0].courseTitle").value("Secure Coding Basics"))
                .andExpect(jsonPath("$.content[0].courseCategory").value("Security"))
                .andExpect(jsonPath("$.content[0].completionDate").value("2026-10-05"))
                .andExpect(jsonPath("$.content[0].provider").isNotEmpty())
                .andExpect(jsonPath("$.content[0].sourceSystem").value("PROVIDER_EXTRACT"))
                .andExpect(jsonPath("$.content[1].courseTitle").exists());
        activitiesOf(report.getId(), training(), "?status=COMPLETED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
        activitiesOf(report.getId(), training(), "?status=IN_PROGRESS")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].courseTitle").value("Angular Signals"))
                .andExpect(jsonPath("$.content[0].status").value("IN_PROGRESS"));
        activitiesOf(report.getId(), training(), "?status=NOT_STARTED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
        activitiesOf(report.getId(), training(), "?size=2&page=1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        activitiesOf(stranger.getId(), training(), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
        activitiesOf(UUID.randomUUID(), training(), "").andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/employees/" + report.getId() + "/activities"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void managerReadsDirectReportsButNotOtherEmployees() throws Exception {
        String token = manager();
        activitiesOf(report.getId(), token, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
        activitiesOf(manager.getId(), token, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        // Same answer as GET /employees/{id}: out-of-scope employees are not disclosed.
        activitiesOf(stranger.getId(), token, "").andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/employees/" + stranger.getId()).header("Authorization", token))
                .andExpect(status().isNotFound());
    }

    @Test
    void employeeReadsOnlyOwnActivities() throws Exception {
        String token = employee();
        activitiesOf(report.getId(), token, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
        activitiesOf(stranger.getId(), token, "").andExpect(status().isNotFound());
        activitiesOf(manager.getId(), token, "").andExpect(status().isNotFound());
    }

    @Test
    void requestsCanBeFilteredByEmployeeWithinTheRoleScope() throws Exception {
        requestsFor(report.getId(), training())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].requestCode").value("E360-R1"));
        requestsFor(stranger.getId(), training())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].requestCode").value("E360-R2"));

        requestsFor(report.getId(), manager())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
        // A manager cannot reach a non-report through the filter: the role scope still applies.
        requestsFor(stranger.getId(), manager())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        requestsFor(report.getId(), employee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
        requestsFor(stranger.getId(), employee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        requestsFor(manager.getId(), employee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }
}
