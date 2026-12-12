package com.talentflow_api.imports.handler;

import com.talentflow_api.common.text.Emails;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.CellValues;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ChangeTracker;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import com.talentflow_api.organization.domain.EmailAliasSource;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.domain.EmployeeContractHistory;
import com.talentflow_api.organization.domain.EmployeeEmailAlias;
import com.talentflow_api.organization.repository.EmployeeContractHistoryRepository;
import com.talentflow_api.organization.repository.EmployeeEmailAliasRepository;
import com.talentflow_api.organization.service.EmployeeIdentityIndex;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.organization.service.IdentityMatch;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Employee_Contract_History: earlier contractual states keyed by (PersonReference, SourceRow). PersonReference is
 * the only accepted link to the current person; historical emails become aliases of that person. History never
 * creates employees or headcount.
 */
@Component
public class ContractHistoryImportHandler implements ImportSourceHandler {

    private final EmployeeContractHistoryRepository historyRepository;
    private final EmployeeEmailAliasRepository aliasRepository;
    private final EmployeeIdentityResolver identityResolver;

    public ContractHistoryImportHandler(
            EmployeeContractHistoryRepository historyRepository,
            EmployeeEmailAliasRepository aliasRepository,
            EmployeeIdentityResolver identityResolver) {
        this.historyRepository = historyRepository;
        this.aliasRepository = aliasRepository;
        this.identityResolver = identityResolver;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.CONTRACT_HISTORY;
    }

    @Override
    public Set<String> requiredHeaders() {
        Set<String> headers = new HashSet<>(HrEmployeeRecord.HEADERS);
        headers.add("PersonReference");
        headers.add("SourceRow");
        return headers;
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String personReference = Emails.normalizeOrNull(record.require("PersonReference"));
        Integer sourceRow = CellValues.integer(record, "SourceRow");
        if (sourceRow == null) {
            throw new InvalidRowException("Missing required value for column 'SourceRow'");
        }
        if (!context.firstOccurrence(personReference + "#" + sourceRow)) {
            return RowOutcome.duplicate(
                    ImportDiagnosticCode.DUPLICATE_IN_FILE, "Same PersonReference/SourceRow earlier in file", null);
        }
        HrEmployeeRecord hr = HrEmployeeRecord.from(record);
        EmployeeIdentityIndex index = index(context);
        IdentityMatch match = index.resolve(personReference);
        Employee employee = match instanceof IdentityMatch.Matched matched ? matched.employee() : null;

        EmployeeContractHistory history = histories(context).get(personReference + "#" + sourceRow);
        boolean created = history == null;
        if (created) {
            history = new EmployeeContractHistory();
            history.setPersonReference(personReference);
            history.setSourceRow(sourceRow);
        }
        ChangeTracker c = new ChangeTracker();
        apply(history, hr, employee, c);
        if (created || c.changed()) {
            historyRepository.save(history);
            histories(context).put(personReference + "#" + sourceRow, history);
        }

        List<String> aliasConflicts = new ArrayList<>();
        boolean aliasAdded = employee != null && registerAliases(index, employee, hr, aliasConflicts);
        boolean changed = created || c.changed() || aliasAdded;

        if (employee == null) {
            String reason = match instanceof IdentityMatch.Ambiguous ambiguous
                    ? "PersonReference matches " + ambiguous.candidates() + " employees"
                    : "PersonReference does not identify a current employee";
            RowOutcome base = match instanceof IdentityMatch.Ambiguous
                    ? RowOutcome.ambiguous(reason + "; history kept unlinked", null)
                    : RowOutcome.unmatched(reason + "; history kept unlinked", null);
            return base;
        }
        RowOutcome outcome = changed
                ? RowOutcome.imported((created ? "created" : "updated") + " history row " + sourceRow)
                : RowOutcome.unchanged("Contract history row " + sourceRow);
        if (!aliasConflicts.isEmpty()) {
            outcome = outcome.withWarning(
                    ImportDiagnosticCode.EMAIL_ALIAS_CONFLICT, String.join("; ", aliasConflicts), changed);
        }
        return outcome;
    }

    private EmployeeIdentityIndex index(ImportContext context) {
        return context.state(EmployeeIdentityIndex.KEY, identityResolver::loadIndex);
    }

    private Map<String, EmployeeContractHistory> histories(ImportContext context) {
        return context.state("contract.histories", () -> {
            Map<String, EmployeeContractHistory> byKey = new HashMap<>();
            for (EmployeeContractHistory history : historyRepository.findAllWithEmployee()) {
                byKey.put(history.getPersonReference() + "#" + history.getSourceRow(), history);
            }
            return byKey;
        });
    }

    private boolean registerAliases(
            EmployeeIdentityIndex index, Employee employee, HrEmployeeRecord hr, List<String> conflicts) {
        boolean added = false;
        for (String email : Stream.of(hr.emailKlx(), hr.email(), hr.clientEmail())
                .filter(Objects::nonNull)
                .distinct()
                .toList()) {
            IdentityMatch match = index.resolve(email);
            if (match instanceof IdentityMatch.Matched matched) {
                if (!matched.employee().equals(employee)) {
                    conflicts.add("Historical email " + email + " belongs to another employee");
                }
                continue;
            }
            if (match instanceof IdentityMatch.Ambiguous) {
                conflicts.add("Historical email " + email + " is ambiguous");
                continue;
            }
            EmployeeEmailAlias alias = new EmployeeEmailAlias();
            alias.setEmployee(employee);
            alias.setEmail(email);
            alias.setSource(EmailAliasSource.CONTRACT_HISTORY);
            aliasRepository.save(alias);
            index.bind(email, employee);
            added = true;
        }
        return added;
    }

    private static void apply(EmployeeContractHistory h, HrEmployeeRecord hr, Employee employee, ChangeTracker c) {
        c.set(h::getEmployee, h::setEmployee, employee);
        c.set(h::getFullName, h::setFullName, hr.fullName());
        c.set(h::getShortName, h::setShortName, hr.shortName());
        c.set(h::getEmployeeType, h::setEmployeeType, hr.employeeType());
        c.set(h::getInternalKlxCode, h::setInternalKlxCode, hr.internalKlxCode());
        c.set(h::getExternalKlxCode, h::setExternalKlxCode, hr.externalKlxCode());
        c.set(h::getOrganization, h::setOrganization, hr.organization());
        c.set(h::getBusinessUnitName, h::setBusinessUnitName, hr.businessUnit());
        c.set(h::getOtherBu, h::setOtherBu, hr.otherBu());
        c.set(h::getTeamName, h::setTeamName, hr.team());
        c.set(h::getOtherTeam, h::setOtherTeam, hr.otherTeam());
        c.set(h::getEmail, h::setEmail, hr.email());
        c.set(h::getEmailKlx, h::setEmailKlx, hr.emailKlx());
        c.set(h::getClientEmail, h::setClientEmail, hr.clientEmail());
        c.set(h::getProfile, h::setProfile, hr.profile());
        c.set(h::getSeniority, h::setSeniority, hr.seniority());
        c.set(h::getEntryDate, h::setEntryDate, hr.entryDate());
        c.set(h::getInternalizationDate, h::setInternalizationDate, hr.internalizationDate());
        c.set(h::getLeaveDate, h::setLeaveDate, hr.leaveDate());
        c.set(h::getWindowsAccount, h::setWindowsAccount, hr.windowsAccount());
        c.set(h::getHrRole, h::setHrRole, hr.hrRole());
        c.set(h::getManagerName, h::setManagerName, hr.managerName());
        c.set(h::getManagerEmail, h::setManagerEmail, hr.managerEmail());
        c.set(h::getFrenchSpeaker, h::setFrenchSpeaker, hr.frenchSpeaker());
        c.set(h::getEnglishSpeaker, h::setEnglishSpeaker, hr.englishSpeaker());
        c.set(h::getPortugueseSpeaker, h::setPortugueseSpeaker, hr.portugueseSpeaker());
        c.set(h::getDateOfBirth, h::setDateOfBirth, hr.dateOfBirth());
        c.set(h::getGender, h::setGender, hr.gender());
        c.set(h::getNationality, h::setNationality, hr.nationality());
        c.set(h::getHardSkills, h::setHardSkills, hr.hardSkills());
        c.set(h::getSoftSkills, h::setSoftSkills, hr.softSkills());
        c.set(h::getJobTitle, h::setJobTitle, hr.jobTitle());
        c.set(h::getCommentary, h::setCommentary, hr.commentary());
        c.set(h::getActive, h::setActive, hr.active());
        c.set(h::getInvited, h::setInvited, hr.invited());
    }
}
