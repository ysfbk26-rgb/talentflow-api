package com.talentflow_api.organization.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.organization.domain.BusinessUnit;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.domain.EmployeeType;
import com.talentflow_api.organization.repository.BusinessUnitRepository;
import com.talentflow_api.organization.repository.EmployeeContractHistoryRepository;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.repository.EmployeeSecondaryBusinessUnitRepository;
import com.talentflow_api.organization.service.EmployeeQueryService.EmployeeFilter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

class EmployeeQueryServiceTest {

    private final EmployeeRepository employeeRepository = mock(EmployeeRepository.class);
    private final BusinessUnitRepository businessUnitRepository = mock(BusinessUnitRepository.class);
    private final EmployeeContractHistoryRepository historyRepository = mock(EmployeeContractHistoryRepository.class);
    private final EmployeeSecondaryBusinessUnitRepository secondaryRepository =
            mock(EmployeeSecondaryBusinessUnitRepository.class);
    private final EmployeeAccessPolicy accessPolicy = mock(EmployeeAccessPolicy.class);
    private final EmployeeQueryService service = new EmployeeQueryService(
            employeeRepository,
            businessUnitRepository,
            historyRepository,
            secondaryRepository,
            accessPolicy,
            employeeId -> List.of());

    private final UUID employeeId = UUID.randomUUID();

    @Test
    void searchMapsRepositoryPage() {
        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.All());
        Employee employee = EmployeeIdentityResolverTest.employee("Ada Lovelace");
        employee.setEmployeeType(EmployeeType.INTERNAL);
        employee.setPersonReference("P1");
        when(employeeRepository.findAll(any(Specification.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(employee)));

        var page = service.search(trainingUser(), new EmployeeFilter("ada", null, null, null), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().getFirst().fullName()).isEqualTo("Ada Lovelace");
    }

    @Test
    void getReturnsDetailForInScopeEmployeeOrNotFound() {
        Employee employee = EmployeeIdentityResolverTest.employee("Ada Lovelace");
        employee.setId(employeeId);
        employee.setPersonReference("P1");
        employee.setEmployeeType(EmployeeType.INTERNAL);
        employee.setActive(true);
        BusinessUnit unit = new BusinessUnit();
        unit.setId(UUID.randomUUID());
        unit.setCanonicalName("Engineering");
        unit.setIfcamStructureExternalId("BU-1");
        employee.setPrimaryBusinessUnit(unit);
        when(employeeRepository.findById(employeeId)).thenReturn(Optional.of(employee));
        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.All());
        when(secondaryRepository.findByEmployeeIdOrderBySourceOrder(employeeId)).thenReturn(List.of());
        when(historyRepository.findByEmployeeIdOrderBySourceRow(employeeId)).thenReturn(List.of());
        when(employeeRepository.countByManagerId(employeeId)).thenReturn(2L);

        var detail = service.get(trainingUser(), employeeId);
        assertThat(detail.id()).isEqualTo(employeeId);
        assertThat(detail.directReportCount()).isEqualTo(2);
        assertThat(detail.businessUnit().name()).isEqualTo("Engineering");

        when(accessPolicy.scopeFor(any())).thenReturn(new EmployeeScope.Nobody());
        assertThatThrownBy(() -> service.get(trainingUser(), employeeId)).isInstanceOf(ResourceNotFoundException.class);

        UUID missing = UUID.randomUUID();
        when(employeeRepository.findById(missing)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(trainingUser(), missing)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void businessUnitsListsCanonicalOrder() {
        BusinessUnit unit = new BusinessUnit();
        unit.setId(UUID.randomUUID());
        unit.setCanonicalName("Alpha");
        unit.setIfcamStructureExternalId("A");
        when(businessUnitRepository.findAllByOrderByCanonicalNameAsc()).thenReturn(List.of(unit));

        assertThat(service.businessUnits())
                .hasSize(1)
                .first()
                .satisfies(ref -> assertThat(ref.name()).isEqualTo("Alpha"));
    }

    private static CurrentUser trainingUser() {
        return new CurrentUser() {
            @Override
            public UUID id() {
                return UUID.randomUUID();
            }

            @Override
            public String email() {
                return "training@example.invalid";
            }

            @Override
            public AppRole role() {
                return AppRole.TRAINING;
            }
        };
    }
}
