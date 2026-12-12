package com.talentflow_api.organization.service;

import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.organization.domain.BusinessUnit;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.BusinessUnitRepository;
import com.talentflow_api.organization.repository.EmployeeContractHistoryRepository;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.repository.EmployeeSecondaryBusinessUnitRepository;
import com.talentflow_api.organization.service.EmployeeDtos.BusinessUnitRef;
import com.talentflow_api.organization.service.EmployeeDtos.ContractHistoryEntry;
import com.talentflow_api.organization.service.EmployeeDtos.EmployeeDetail;
import com.talentflow_api.organization.service.EmployeeDtos.EmployeeRef;
import com.talentflow_api.organization.service.EmployeeDtos.EmployeeSummary;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Role-scoped employee and business-unit reads. */
@Service
@Transactional(readOnly = true)
public class EmployeeQueryService {

    public enum StatusFilter {
        ACTIVE,
        INACTIVE
    }

    public record EmployeeFilter(String search, String email, UUID businessUnitId, StatusFilter status) {}

    private final EmployeeRepository employeeRepository;
    private final BusinessUnitRepository businessUnitRepository;
    private final EmployeeContractHistoryRepository historyRepository;
    private final EmployeeSecondaryBusinessUnitRepository secondaryRepository;
    private final EmployeeAccessPolicy accessPolicy;
    private final EmployeeSkillsReader skillsReader;

    public EmployeeQueryService(
            EmployeeRepository employeeRepository,
            BusinessUnitRepository businessUnitRepository,
            EmployeeContractHistoryRepository historyRepository,
            EmployeeSecondaryBusinessUnitRepository secondaryRepository,
            EmployeeAccessPolicy accessPolicy,
            EmployeeSkillsReader skillsReader) {
        this.employeeRepository = employeeRepository;
        this.businessUnitRepository = businessUnitRepository;
        this.historyRepository = historyRepository;
        this.secondaryRepository = secondaryRepository;
        this.accessPolicy = accessPolicy;
        this.skillsReader = skillsReader;
    }

    public Page<EmployeeSummary> search(CurrentUser user, EmployeeFilter filter, Pageable pageable) {
        EmployeeScope scope = accessPolicy.scopeFor(user);
        return employeeRepository
                .findAll(specification(scope, filter), pageable)
                .map(EmployeeSummary::from);
    }

    public EmployeeDetail get(CurrentUser user, UUID id) {
        Employee employee =
                employeeRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Employee", id));
        if (!EmployeeAccessPolicy.allows(accessPolicy.scopeFor(user), employee)) {
            // Out-of-scope employees are reported as absent so identifiers cannot be probed.
            throw new ResourceNotFoundException("Employee", id);
        }
        List<BusinessUnitRef> secondary = secondaryRepository.findByEmployeeIdOrderBySourceOrder(id).stream()
                .map(membership -> BusinessUnitRef.from(membership.getBusinessUnit()))
                .toList();
        List<ContractHistoryEntry> history = historyRepository.findByEmployeeIdOrderBySourceRow(id).stream()
                .map(ContractHistoryEntry::from)
                .toList();
        return new EmployeeDetail(
                employee.getId(),
                employee.getPersonReference(),
                employee.getFullName(),
                employee.getShortName(),
                employee.getEmployeeType(),
                employee.getInternalKlxCode(),
                employee.getExternalKlxCode(),
                employee.getOrganization(),
                BusinessUnitRef.from(employee.getPrimaryBusinessUnit()),
                secondary,
                employee.getTeamName(),
                employee.getOtherTeam(),
                employee.getEmailKlx(),
                employee.getEmail(),
                employee.getClientEmail(),
                employee.getProfile(),
                employee.getSeniority(),
                employee.getJobTitle(),
                employee.getHrRole(),
                employee.getEntryDate(),
                employee.getInternalizationDate(),
                employee.getLeaveDate(),
                EmployeeRef.from(employee.getManager()),
                employee.getManagerEmail(),
                employeeRepository.countByManagerId(id),
                employee.isActive(),
                employee.isInvited(),
                history,
                skillsReader.skillsOf(id),
                employee.getSkillsReviewedAt());
    }

    public List<BusinessUnitRef> businessUnits() {
        return businessUnitRepository.findAllByOrderByCanonicalNameAsc().stream()
                .map(BusinessUnitRef::from)
                .toList();
    }

    static Specification<Employee> specification(EmployeeScope scope, EmployeeFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            switch (scope) {
                case EmployeeScope.All ignored -> {}
                case EmployeeScope.Self self -> predicates.add(cb.equal(root.get("id"), self.employeeId()));
                case EmployeeScope.Team team -> {
                    Join<Employee, Employee> manager = root.join("manager", JoinType.LEFT);
                    predicates.add(cb.or(
                            cb.equal(root.get("id"), team.managerId()), cb.equal(manager.get("id"), team.managerId())));
                }
                case EmployeeScope.Nobody ignored -> predicates.add(cb.disjunction());
            }
            if (filter.search() != null && !filter.search().isBlank()) {
                String like = "%" + filter.search().strip().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("fullName")), like),
                        cb.like(cb.lower(root.get("emailKlx")), like),
                        cb.like(cb.lower(root.get("internalKlxCode")), like),
                        cb.like(cb.lower(root.get("externalKlxCode")), like),
                        cb.like(cb.lower(root.get("jobTitle")), like)));
            }
            if (filter.email() != null && !filter.email().isBlank()) {
                String email = filter.email().strip().toLowerCase(Locale.ROOT);
                predicates.add(cb.or(
                        cb.equal(cb.lower(root.get("emailKlx")), email),
                        cb.equal(cb.lower(root.get("email")), email),
                        cb.equal(cb.lower(root.get("clientEmail")), email)));
            }
            if (filter.businessUnitId() != null) {
                Join<Employee, BusinessUnit> unit = root.join("primaryBusinessUnit", JoinType.LEFT);
                predicates.add(cb.equal(unit.get("id"), filter.businessUnitId()));
            }
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("active"), filter.status() == StatusFilter.ACTIVE));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
