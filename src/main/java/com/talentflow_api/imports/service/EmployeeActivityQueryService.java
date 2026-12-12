package com.talentflow_api.imports.service;

import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.imports.repository.LearningActivityRepository;
import com.talentflow_api.imports.service.EmployeeActivityDtos.ActivityStatus;
import com.talentflow_api.imports.service.EmployeeActivityDtos.EmployeeActivityDto;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Role-scoped read of one employee's learning history, with the same visibility as the employee profile. */
@Service
@Transactional(readOnly = true)
public class EmployeeActivityQueryService {

    private final LearningActivityRepository activities;
    private final EmployeeRepository employees;
    private final EmployeeAccessPolicy accessPolicy;

    public EmployeeActivityQueryService(
            LearningActivityRepository activities, EmployeeRepository employees, EmployeeAccessPolicy accessPolicy) {
        this.activities = activities;
        this.employees = employees;
        this.accessPolicy = accessPolicy;
    }

    public Page<EmployeeActivityDto> list(CurrentUser user, UUID employeeId, ActivityStatus status, Pageable pageable) {
        Employee employee =
                employees.findById(employeeId).orElseThrow(() -> new ResourceNotFoundException("Employee", employeeId));
        if (!EmployeeAccessPolicy.allows(accessPolicy.scopeFor(user), employee)) {
            // Same rule as GET /employees/{id}: out-of-scope employees are reported as absent.
            throw new ResourceNotFoundException("Employee", employeeId);
        }
        return activities
                .findForEmployee(employeeId, status == null ? "ALL" : status.name(), pageable)
                .map(EmployeeActivityDto::from);
    }
}
