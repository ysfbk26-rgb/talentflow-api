package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.auth.security.JwtCurrentUser;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.notifications.service.NotificationService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

class CareerPathServiceTest {

    private final SkillSignals signals = mock(SkillSignals.class);
    private final EmployeeAccessPolicy accessPolicy = mock(EmployeeAccessPolicy.class);
    private final BusinessParameterService parameters = mock(BusinessParameterService.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AuditTrail auditTrail = mock(AuditTrail.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final CareerPathService service = new CareerPathService(
            signals, accessPolicy, parameters, notifications, auditTrail, jdbc, new ObjectMapper());

    @Test
    void staticHelpers() {
        assertThat(CareerPathService.stage("Introduction to leadership")).isEqualTo("foundation");
        assertThat(CareerPathService.stage("Hands-on practice with Docker")).isEqualTo("practice");
        assertThat(CareerPathService.stage("Azure certification exam prep")).isEqualTo("prove");
        assertThat(CareerPathService.providerLabel("LINKEDIN")).isEqualTo("LinkedIn Learning");
        assertThat(CareerPathService.providerLabel(null)).isEmpty();
        assertThat(CareerPathService.hoursText(0.5)).isEqualTo("30 minutes");
        assertThat(CareerPathService.hoursText(2)).isEqualTo("2 hours");
        assertThat(CareerPathService.firstName(null)).isEqualTo("They");
        assertThat(CareerPathService.firstName("  Maria Silva  ")).isEqualTo("Maria");
        assertThat(CareerPathService.suggestions(
                        new SkillSignals.Person(UUID.randomUUID(), "A", "Developer", null, null, null, "engineering")))
                .first()
                .contains("tech lead");
    }

    @Test
    void relevanceScoresEnglishPluralsightFirstSkill() {
        UUID id = UUID.randomUUID();
        SkillSignals.Course course = new SkillSignals.Course(
                id,
                "PLURALSIGHT",
                "Introduction to Docker for beginners",
                null,
                true,
                1.0,
                false,
                List.of("cloud", "code"));
        SkillTaxonomy.Role role = SkillTaxonomy.roleFor("tech lead").orElseThrow();
        double score = CareerPathService.relevance(course, "cloud", role);
        assertThat(score).isGreaterThan(3.0);
    }

    @Test
    void buildRejectsShortOrUnclearGoals() {
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "e@example.invalid", AppRole.EMPLOYEE);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Self(UUID.randomUUID()));

        assertThatThrownBy(() -> service.build(user, new CareerPathService.CareerPathRequest("ok", null, null)))
                .isInstanceOf(DomainException.class)
                .extracting(DomainException::getCode)
                .isEqualTo("CAREER_PATH_GOAL_REQUIRED");

        assertThatThrownBy(() ->
                        service.build(user, new CareerPathService.CareerPathRequest("learn knitting", null, null)))
                .isInstanceOf(DomainException.class)
                .extracting(DomainException::getCode)
                .isEqualTo("CAREER_PATH_GOAL_UNCLEAR");
    }

    @Test
    void buildPlansRouteForTechLeadGoal() {
        UUID employeeId = UUID.randomUUID();
        UUID courseId = UUID.randomUUID();
        LocalDate ref = LocalDate.of(2026, 3, 1);
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "e@example.invalid", AppRole.EMPLOYEE);
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Self(employeeId));
        when(parameters.referenceDate()).thenReturn(ref);
        SkillSignals.Person person =
                new SkillSignals.Person(employeeId, "Alex Rivera", "Developer", null, null, null, "engineering");
        when(signals.people(employeeId)).thenReturn(List.of(person));
        SkillSignals.Course docker = new SkillSignals.Course(
                courseId, "LINKEDIN", "Docker essentials introduction", null, true, 1.25, true, List.of("cloud"));
        when(signals.courses()).thenReturn(Map.of(courseId, docker));
        when(signals.learning(any(), eq(employeeId), eq(ref))).thenReturn(Map.of());
        when(jdbc.queryForList(any(String.class), eq(String.class), any())).thenReturn(List.of());

        CareerPathService.CareerPathDto dto = service.build(
                user, new CareerPathService.CareerPathRequest("I want to become a tech lead", employeeId, 3));

        assertThat(dto.targetRoleId()).isEqualTo("tech-lead");
        assertThat(dto.self()).isTrue();
        assertThat(dto.steps()).isNotEmpty();
        assertThat(dto.readinessNow()).isLessThan(dto.readinessAfter());
        assertThat(dto.steps().stream().anyMatch(s -> courseId.equals(s.courseId())))
                .isTrue();
    }

    @Test
    void buildEmployeeNotFound() {
        UUID employeeId = UUID.randomUUID();
        JwtCurrentUser user = new JwtCurrentUser(UUID.randomUUID(), "m@example.invalid", AppRole.MANAGER);
        UUID managerId = UUID.randomUUID();
        when(accessPolicy.scopeFor(user)).thenReturn(new EmployeeScope.Team(managerId));
        when(signals.people(employeeId)).thenReturn(List.of());

        assertThatThrownBy(() -> service.build(
                        user,
                        new CareerPathService.CareerPathRequest("I want to become a team lead", employeeId, null)))
                .isInstanceOf(DomainException.class)
                .extracting(DomainException::getCode)
                .isEqualTo("EMPLOYEE_NOT_FOUND");
    }
}
