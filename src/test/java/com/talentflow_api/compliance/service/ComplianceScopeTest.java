package com.talentflow_api.compliance.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentflow_api.organization.service.EmployeeScope;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ComplianceScopeTest {

    @Test
    void clauseBindsScopeParameters() {
        UUID id = UUID.randomUUID();
        List<Object> selfArgs = new ArrayList<>();
        assertThat(ComplianceScope.clause(new EmployeeScope.Self(id), selfArgs)).isEqualTo("e.id = ?");
        assertThat(selfArgs).containsExactly(id);

        List<Object> teamArgs = new ArrayList<>();
        UUID manager = UUID.randomUUID();
        assertThat(ComplianceScope.clause(new EmployeeScope.Team(manager), teamArgs))
                .isEqualTo("(e.id = ? or e.manager_id = ?)");
        assertThat(teamArgs).containsExactly(manager, manager);

        assertThat(ComplianceScope.clause(new EmployeeScope.All(), List.of())).isEqualTo("true");
        assertThat(ComplianceScope.clause(new EmployeeScope.Nobody(), List.of()))
                .isEqualTo("false");
    }

    @Test
    void labelMatchesScope() {
        assertThat(ComplianceScope.label(new EmployeeScope.All())).isEqualTo("ORGANIZATION");
        assertThat(ComplianceScope.label(new EmployeeScope.Self(UUID.randomUUID())))
                .isEqualTo("SELF");
        assertThat(ComplianceScope.label(new EmployeeScope.Team(UUID.randomUUID())))
                .isEqualTo("TEAM");
        assertThat(ComplianceScope.label(new EmployeeScope.Nobody())).isEqualTo("NONE");
    }
}
