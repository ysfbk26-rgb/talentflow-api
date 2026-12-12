package com.talentflow_api.organization.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.auth.security.JwtCurrentUser;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.organization.domain.Employee;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EmployeeAccessPolicyTest {

    private final EmployeeIdentityResolver resolver = mock(EmployeeIdentityResolver.class);
    private final EmployeeAccessPolicy policy = new EmployeeAccessPolicy(resolver);

    private static JwtCurrentUser session(String email, AppRole role) {
        return new JwtCurrentUser(UUID.randomUUID(), email, role);
    }

    @Test
    void trainingAndFinanceSeeEveryone() {
        assertThat(policy.scopeFor(session("p@example.invalid", AppRole.TRAINING)))
                .isInstanceOf(EmployeeScope.All.class);
        assertThat(policy.scopeFor(session("p@example.invalid", AppRole.FINANCE)))
                .isInstanceOf(EmployeeScope.All.class);
    }

    @Test
    void managerSeesThemselfAndResolvedDirectReportsOnly() {
        Employee manager = EmployeeIdentityResolverTest.employee("Adriana Ramos");
        Employee report = EmployeeIdentityResolverTest.employee("Tiago");
        report.setManager(manager);
        Employee stranger = EmployeeIdentityResolverTest.employee("Other");
        when(resolver.findUnique("adriana.ramos.01875@example.invalid")).thenReturn(Optional.of(manager));

        EmployeeScope scope = policy.scopeFor(session("adriana.ramos.01875@example.invalid", AppRole.MANAGER));

        assertThat(scope).isEqualTo(new EmployeeScope.Team(manager.getId()));
        assertThat(EmployeeAccessPolicy.allows(scope, manager)).isTrue();
        assertThat(EmployeeAccessPolicy.allows(scope, report)).isTrue();
        assertThat(EmployeeAccessPolicy.allows(scope, stranger)).isFalse();
    }

    @Test
    void employeeSeesOnlySelfAndUnlinkedSessionSeesNobody() {
        Employee self = EmployeeIdentityResolverTest.employee("Adriana Esteves");
        when(resolver.findUnique("adriana.esteves.00279@example.invalid")).thenReturn(Optional.of(self));

        EmployeeScope scope = policy.scopeFor(session("adriana.esteves.00279@example.invalid", AppRole.EMPLOYEE));
        assertThat(EmployeeAccessPolicy.allows(scope, self)).isTrue();
        assertThat(EmployeeAccessPolicy.allows(scope, EmployeeIdentityResolverTest.employee("x")))
                .isFalse();

        assertThat(policy.scopeFor(session("nobody@example.invalid", AppRole.EMPLOYEE)))
                .isInstanceOf(EmployeeScope.Nobody.class);
    }
}
