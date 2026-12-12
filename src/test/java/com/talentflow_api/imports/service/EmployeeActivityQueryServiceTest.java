package com.talentflow_api.imports.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.imports.domain.LearningActivity;
import com.talentflow_api.imports.repository.LearningActivityRepository;
import com.talentflow_api.imports.service.EmployeeActivityDtos.ActivityStatus;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class EmployeeActivityQueryServiceTest {

    private final LearningActivityRepository activities = mock(LearningActivityRepository.class);
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final EmployeeAccessPolicy accessPolicy = mock(EmployeeAccessPolicy.class);
    private final EmployeeActivityQueryService service =
            new EmployeeActivityQueryService(activities, employees, accessPolicy);

    private final UUID employeeId = UUID.randomUUID();

    @Test
    void listReturnsMappedActivitiesOrNotFound() {
        Employee employee = new Employee();
        employee.setFullName("Tiago");
        employee.setId(employeeId);
        when(employees.findById(employeeId)).thenReturn(Optional.of(employee));
        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.All());
        LearningActivity activity = new LearningActivity();
        activity.setId(UUID.randomUUID());
        activity.setActivityDate(LocalDate.of(2026, 1, 15));
        activity.setContentName("Course");
        activity.setCompleted(true);
        activity.setCreatedAt(Instant.parse("2026-01-15T10:00:00Z"));
        when(activities.findForEmployee(eq(employeeId), eq("COMPLETED"), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(activity)));

        var page = service.list(managerUser(), employeeId, ActivityStatus.COMPLETED, PageRequest.of(0, 10));
        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().getFirst().courseTitle()).isEqualTo("Course");

        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.Nobody());
        assertThatThrownBy(() -> service.list(managerUser(), employeeId, null, PageRequest.of(0, 10)))
                .isInstanceOf(ResourceNotFoundException.class);

        UUID missing = UUID.randomUUID();
        when(employees.findById(missing)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.list(managerUser(), missing, null, PageRequest.of(0, 10)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static CurrentUser managerUser() {
        return new CurrentUser() {
            @Override
            public UUID id() {
                return UUID.randomUUID();
            }

            @Override
            public String email() {
                return "manager@example.invalid";
            }

            @Override
            public AppRole role() {
                return AppRole.MANAGER;
            }
        };
    }
}
