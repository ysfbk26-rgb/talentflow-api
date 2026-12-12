package com.talentflow_api.organization.service;

import java.util.UUID;

/** Which employees the current session may read. */
public sealed interface EmployeeScope {

    /** TRAINING and FINANCE. */
    record All() implements EmployeeScope {}

    /** MANAGER: themself and their resolved direct reports. */
    record Team(UUID managerId) implements EmployeeScope {}

    /** EMPLOYEE: only themself. */
    record Self(UUID employeeId) implements EmployeeScope {}

    /** Session not linked to any employee: nothing. */
    record Nobody() implements EmployeeScope {}
}
