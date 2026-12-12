package com.talentflow_api.common.security;

/**
 * Application roles. A session carries exactly one of these. Assigning several roles to a person
 * does not combine their permissions; login selects one role.
 */
public enum AppRole {
    EMPLOYEE,
    MANAGER,
    TRAINING,
    FINANCE
}
