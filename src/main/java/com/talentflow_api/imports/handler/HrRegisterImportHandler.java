package com.talentflow_api.imports.handler;

import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ChangeTracker;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.organization.domain.BusinessUnit;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.domain.EmployeeMovement;
import com.talentflow_api.organization.domain.EmployeeSecondaryBusinessUnit;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.repository.EmployeeSecondaryBusinessUnitRepository;
import com.talentflow_api.organization.service.BusinessUnitResolver;
import com.talentflow_api.organization.service.EmployeeIdentityIndex;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.organization.service.IdentityMatch;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * KLx360 current HR register: upserts one employee per person reference, resolves the primary BU (first in source
 * order, documented aliases, never Other BU) and secondary BUs, then links managers by email once every row is
 * known. Unresolved managers, self-links and cycles are cleared and reported; they never grant direct-report access.
 */
@Component
public class HrRegisterImportHandler implements ImportSourceHandler {

    private static final String PENDING_MANAGERS = "hr.pendingManagers";

    private final EmployeeRepository employeeRepository;
    private final EmployeeSecondaryBusinessUnitRepository secondaryRepository;
    private final BusinessUnitResolver businessUnitResolver;
    private final EmployeeIdentityResolver identityResolver;
    private final com.talentflow_api.organization.service.MovementService movementService;

    public HrRegisterImportHandler(
            EmployeeRepository employeeRepository,
            EmployeeSecondaryBusinessUnitRepository secondaryRepository,
            BusinessUnitResolver businessUnitResolver,
            EmployeeIdentityResolver identityResolver,
            @org.springframework.context.annotation.Lazy
                    com.talentflow_api.organization.service.MovementService movementService) {
        this.movementService = movementService;
        this.employeeRepository = employeeRepository;
        this.secondaryRepository = secondaryRepository;
        this.businessUnitResolver = businessUnitResolver;
        this.identityResolver = identityResolver;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.HR_REGISTER;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.copyOf(HrEmployeeRecord.HEADERS);
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        HrEmployeeRecord hr = HrEmployeeRecord.from(record);
        String personReference = hr.personReference();
        if (personReference == null) {
            throw new InvalidRowException("The row has no Email K Lx, Email or Client Email");
        }
        if (hr.fullName() == null || hr.employeeType() == null) {
            throw new InvalidRowException("Full Name and Employee Type are required");
        }
        if (!context.firstOccurrence(personReference)) {
            return RowOutcome.duplicate(
                    ImportDiagnosticCode.DUPLICATE_IN_FILE,
                    "Person " + personReference + " appears earlier in this file; first row kept",
                    null);
        }

        EmployeeIdentityIndex index = index(context);
        Employee employee = index.findPerson(personReference);
        if (employee == null) {
            employee = index.firstMatched(hr.emails());
        }
        boolean created = employee == null;
        if (created) {
            employee = new Employee();
        }

        String fingerprintBefore =
                created ? null : com.talentflow_api.organization.service.MovementService.fingerprint(employee);
        ChangeTracker changes = new ChangeTracker();
        List<String> warnings = new ArrayList<>();
        apply(employee, hr, personReference, context.provenance(record.rowNumber()), changes);

        List<String> buNames = BusinessUnitResolver.splitNames(hr.businessUnit());
        BusinessUnit primary = null;
        if (!buNames.isEmpty()) {
            primary = businessUnit(buNames.getFirst(), context).orElse(null);
            if (primary == null) {
                warnings.add("Primary Business Unit '" + buNames.getFirst() + "' is not a supported BU");
            }
        }
        changes.set(employee::getPrimaryBusinessUnit, employee::setPrimaryBusinessUnit, primary);

        if (!created) {
            // Movements already processed once keep their effect over the pre-movement HR register.
            movementService.overlayProcessed(employee, processedMovements(context));
            primary = employee.getPrimaryBusinessUnit();
        }
        index.track(employee);
        boolean fieldsChanged = created
                || !fingerprintBefore.equals(
                        com.talentflow_api.organization.service.MovementService.fingerprint(employee));
        Employee saved = fieldsChanged ? employeeRepository.save(employee) : employee;
        boolean secondaryChanged = syncSecondaryUnits(saved, created, buNames, primary, warnings, context);

        context.<List<PendingManager>>state(PENDING_MANAGERS, ArrayList::new)
                .add(new PendingManager(record.rowNumber(), saved, saved.getManagerEmail()));

        boolean dataChanged = fieldsChanged || secondaryChanged;
        RowOutcome outcome = dataChanged
                ? RowOutcome.imported((created ? "created " : "updated ") + personReference)
                : RowOutcome.unchanged("Employee " + personReference);
        if (!warnings.isEmpty()) {
            outcome = outcome.withWarning(
                    ImportDiagnosticCode.UNKNOWN_BUSINESS_UNIT, String.join("; ", warnings), dataChanged);
        }
        return outcome;
    }

    @Override
    public void complete(ImportContext context) {
        List<PendingManager> pending = context.state(PENDING_MANAGERS, ArrayList::new);
        EmployeeIdentityIndex index = index(context);
        Map<String, Employee> byEmail = new HashMap<>();
        for (PendingManager item : pending) {
            Employee employee = item.employee();
            for (String email : new String[] {employee.getEmailKlx(), employee.getEmail(), employee.getClientEmail()}) {
                if (email != null) {
                    byEmail.putIfAbsent(email.toLowerCase(java.util.Locale.ROOT), employee);
                }
            }
        }
        for (PendingManager item : pending) {
            Employee employee = item.employee();
            Employee manager = null;
            if (item.managerEmail() != null) {
                manager = byEmail.get(item.managerEmail());
                if (manager == null && index.resolve(item.managerEmail()) instanceof IdentityMatch.Matched matched) {
                    manager = matched.employee();
                }
                if (manager == null) {
                    context.warn(
                            item.rowNumber(),
                            ImportDiagnosticCode.MANAGER_UNRESOLVED,
                            "Manager Email " + item.managerEmail() + " does not identify a current employee",
                            !Objects.equals(employee.getManager(), null));
                } else if (manager.equals(employee)) {
                    context.warn(
                            item.rowNumber(),
                            ImportDiagnosticCode.MANAGER_SELF_REFERENCE,
                            "Manager Email points to the employee themself; link removed",
                            employee.getManager() != null);
                    manager = null;
                }
            }
            if (!Objects.equals(employee.getManager(), manager)) {
                employee.setManager(manager);
                context.markChanged(item.rowNumber());
            }
        }
        for (PendingManager item : pending) {
            if (createsCycle(item.employee())) {
                item.employee().setManager(null);
                context.warn(
                        item.rowNumber(),
                        ImportDiagnosticCode.MANAGER_CYCLE,
                        "Manager chain loops back to this employee; link removed",
                        true);
            }
        }
        pending.forEach(item -> employeeRepository.save(item.employee()));
    }

    static boolean createsCycle(Employee start) {
        Set<Employee> visited = new HashSet<>();
        Employee current = start.getManager();
        while (current != null) {
            if (current.equals(start)) {
                return true;
            }
            if (!visited.add(current)) {
                return false;
            }
            current = current.getManager();
        }
        return false;
    }

    private EmployeeIdentityIndex index(ImportContext context) {
        return context.state(EmployeeIdentityIndex.KEY, identityResolver::loadIndex);
    }

    private List<EmployeeMovement> processedMovements(ImportContext context) {
        return context.state("hr.processedMovements", movementService::processedForOverlay);
    }

    private Map<UUID, List<EmployeeSecondaryBusinessUnit>> secondaries(ImportContext context) {
        return context.state("hr.secondaries", () -> {
            Map<UUID, List<EmployeeSecondaryBusinessUnit>> grouped = new HashMap<>();
            for (EmployeeSecondaryBusinessUnit row : secondaryRepository.findAllWithBusinessUnit()) {
                grouped.computeIfAbsent(row.getEmployee().getId(), ignored -> new ArrayList<>())
                        .add(row);
            }
            grouped.values()
                    .forEach(rows -> rows.sort(Comparator.comparingInt(EmployeeSecondaryBusinessUnit::getSourceOrder)));
            return grouped;
        });
    }

    private Optional<BusinessUnit> businessUnit(String name, ImportContext context) {
        Map<String, Optional<BusinessUnit>> cache = context.state("hr.businessUnits", HashMap::new);
        return cache.computeIfAbsent(name, businessUnitResolver::resolve);
    }

    static void apply(
            Employee employee, HrEmployeeRecord hr, String personReference, String provenance, ChangeTracker c) {
        c.set(employee::getPersonReference, employee::setPersonReference, personReference);
        c.set(employee::getFullName, employee::setFullName, hr.fullName());
        c.set(employee::getShortName, employee::setShortName, hr.shortName());
        c.set(employee::getEmployeeType, employee::setEmployeeType, hr.employeeType());
        c.set(employee::getInternalKlxCode, employee::setInternalKlxCode, hr.internalKlxCode());
        c.set(employee::getExternalKlxCode, employee::setExternalKlxCode, hr.externalKlxCode());
        c.set(employee::getOrganization, employee::setOrganization, hr.organization());
        c.set(employee::getTeamName, employee::setTeamName, hr.team());
        c.set(employee::getOtherTeam, employee::setOtherTeam, hr.otherTeam());
        c.set(employee::getEmail, employee::setEmail, hr.email());
        c.set(employee::getEmailKlx, employee::setEmailKlx, hr.emailKlx());
        c.set(employee::getClientEmail, employee::setClientEmail, hr.clientEmail());
        c.set(employee::getProfile, employee::setProfile, hr.profile());
        c.set(employee::getSeniority, employee::setSeniority, hr.seniority());
        c.set(employee::getEntryDate, employee::setEntryDate, hr.entryDate());
        c.set(employee::getInternalizationDate, employee::setInternalizationDate, hr.internalizationDate());
        c.set(employee::getLeaveDate, employee::setLeaveDate, hr.leaveDate());
        c.set(employee::getWindowsAccount, employee::setWindowsAccount, hr.windowsAccount());
        c.set(employee::getHrRole, employee::setHrRole, hr.hrRole());
        c.set(employee::getManagerEmail, employee::setManagerEmail, hr.managerEmail());
        c.set(employee::getFrenchSpeaker, employee::setFrenchSpeaker, hr.frenchSpeaker());
        c.set(employee::getEnglishSpeaker, employee::setEnglishSpeaker, hr.englishSpeaker());
        c.set(employee::getPortugueseSpeaker, employee::setPortugueseSpeaker, hr.portugueseSpeaker());
        c.set(employee::getDateOfBirth, employee::setDateOfBirth, hr.dateOfBirth());
        c.set(employee::getGender, employee::setGender, hr.gender());
        c.set(employee::getNationality, employee::setNationality, hr.nationality());
        c.set(employee::getHardSkills, employee::setHardSkills, hr.hardSkills());
        c.set(employee::getSoftSkills, employee::setSoftSkills, hr.softSkills());
        c.set(employee::getJobTitle, employee::setJobTitle, hr.jobTitle());
        c.set(employee::getCommentary, employee::setCommentary, hr.commentary());
        c.set(employee::isActive, employee::setActive, Boolean.TRUE.equals(hr.active()));
        c.set(employee::isInvited, employee::setInvited, Boolean.TRUE.equals(hr.invited()));
        if (c.changed() || employee.getProvenance() == null) {
            employee.setProvenance(provenance);
        }
    }

    private boolean syncSecondaryUnits(
            Employee employee,
            boolean created,
            List<String> buNames,
            BusinessUnit primary,
            List<String> warnings,
            ImportContext context) {
        Set<BusinessUnit> wanted = new LinkedHashSet<>();
        for (String name : buNames.subList(Math.min(1, buNames.size()), buNames.size())) {
            businessUnit(name, context)
                    .ifPresentOrElse(
                            wanted::add, () -> warnings.add("Secondary Business Unit '" + name + "' is unknown"));
        }
        if (primary != null) {
            wanted.remove(primary);
        }
        List<EmployeeSecondaryBusinessUnit> existing = created || employee.getId() == null
                ? List.of()
                : secondaries(context).getOrDefault(employee.getId(), List.of());
        List<BusinessUnit> existingUnits = existing.stream()
                .map(EmployeeSecondaryBusinessUnit::getBusinessUnit)
                .toList();
        if (existingUnits.equals(List.copyOf(wanted))) {
            return false;
        }
        secondaryRepository.deleteAll(existing);
        secondaryRepository.flush();
        int order = 1;
        for (BusinessUnit unit : wanted) {
            EmployeeSecondaryBusinessUnit membership = new EmployeeSecondaryBusinessUnit();
            membership.setEmployee(employee);
            membership.setBusinessUnit(unit);
            membership.setSourceOrder(order++);
            secondaryRepository.save(membership);
        }
        return true;
    }

    record PendingManager(int rowNumber, Employee employee, String managerEmail) {}
}
