package com.talentflow_api.organization.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.domain.EmployeeEmailAlias;
import com.talentflow_api.organization.repository.EmployeeEmailAliasRepository;
import com.talentflow_api.organization.repository.EmployeeRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

class EmployeeIdentityResolverTest {

    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final EmployeeEmailAliasRepository aliases = mock(EmployeeEmailAliasRepository.class);
    private final EmployeeIdentityResolver resolver = new EmployeeIdentityResolver(employees, aliases);

    static Employee employee(String name) {
        Employee employee = new Employee();
        employee.setId(UUID.randomUUID());
        employee.setFullName(name);
        return employee;
    }

    @Test
    void loadIndexResolvesCurrentEmailsWithoutAQueryPerAddress() {
        Employee tiago = employee("Tiago Almeida");
        tiago.setEmailKlx("tiago.almeida.00002@example.invalid");
        when(employees.findAll()).thenReturn(List.of(tiago));
        when(aliases.findAllWithEmployee()).thenReturn(List.of());

        IdentityMatch match = resolver.loadIndex().resolve("  Tiago.Almeida.00002@EXAMPLE.invalid ");

        assertThat(match).isEqualTo(new IdentityMatch.Matched(tiago));
        verify(employees, never()).findAllByCurrentEmail(ArgumentMatchers.anyString());
    }

    @Test
    void matchesOnTrimmedLowerCaseEmailOnly() {
        Employee tiago = employee("Tiago Almeida");
        when(employees.findAllByCurrentEmail("tiago.almeida.00002@example.invalid"))
                .thenReturn(List.of(tiago));

        IdentityMatch match = resolver.resolve("  Tiago.Almeida.00002@EXAMPLE.invalid ");

        assertThat(match).isEqualTo(new IdentityMatch.Matched(tiago));
    }

    @Test
    void unknownEmailIsUnmatchedAndNeverFallsBackToNames() {
        IdentityMatch match = resolver.resolve("orphan@example.invalid");

        assertThat(match).isEqualTo(new IdentityMatch.Unmatched("orphan@example.invalid"));
        verify(employees, never()).findByPersonReference(ArgumentMatchers.anyString());
    }

    @Test
    void historicalAliasResolvesToCurrentPerson() {
        Employee tiago = employee("Tiago Almeida");
        EmployeeEmailAlias alias = new EmployeeEmailAlias();
        alias.setEmployee(tiago);
        when(aliases.findByEmailIgnoreCase("old@example.invalid")).thenReturn(List.of(alias));

        assertThat(resolver.findUnique("old@example.invalid")).contains(tiago);
    }

    @Test
    void conflictingEvidenceIsAmbiguous() {
        Employee first = employee("A");
        Employee second = employee("B");
        EmployeeEmailAlias alias = new EmployeeEmailAlias();
        alias.setEmployee(second);
        when(employees.findAllByCurrentEmail("shared@example.invalid")).thenReturn(List.of(first));
        when(aliases.findByEmailIgnoreCase("shared@example.invalid")).thenReturn(List.of(alias));

        assertThat(resolver.resolve("shared@example.invalid"))
                .isEqualTo(new IdentityMatch.Ambiguous("shared@example.invalid", 2));
        assertThat(resolver.resolve("  ")).isInstanceOf(IdentityMatch.MissingEmail.class);
    }
}
