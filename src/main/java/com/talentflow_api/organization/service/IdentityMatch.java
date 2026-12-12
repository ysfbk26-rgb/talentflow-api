package com.talentflow_api.organization.service;

import com.talentflow_api.organization.domain.Employee;

/** Outcome of email-only identity resolution. Names are never used as a key. */
public sealed interface IdentityMatch {

    record Matched(Employee employee) implements IdentityMatch {}

    record Unmatched(String normalizedEmail) implements IdentityMatch {}

    record Ambiguous(String normalizedEmail, int candidates) implements IdentityMatch {}

    record MissingEmail() implements IdentityMatch {}
}
