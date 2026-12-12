package com.talentflow_api.organization.service;

import com.talentflow_api.organization.domain.BusinessUnit;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.domain.EmployeeContractHistory;
import com.talentflow_api.organization.domain.EmployeeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read models for employee endpoints. Date of birth, gender and nationality are deliberately not exposed. */
public final class EmployeeDtos {

    private EmployeeDtos() {}

    public record BusinessUnitRef(UUID id, String name, String ifcamStructureExternalId, boolean supported) {
        public static BusinessUnitRef from(BusinessUnit unit) {
            return unit == null
                    ? null
                    : new BusinessUnitRef(
                            unit.getId(),
                            unit.getCanonicalName(),
                            unit.getIfcamStructureExternalId(),
                            unit.isSupported());
        }
    }

    public record EmployeeRef(UUID id, String fullName, String email) {
        public static EmployeeRef from(Employee employee) {
            return employee == null
                    ? null
                    : new EmployeeRef(employee.getId(), employee.getFullName(), primaryEmail(employee));
        }
    }

    public record EmployeeSummary(
            UUID id,
            String fullName,
            String email,
            EmployeeType employeeType,
            String internalKlxCode,
            String externalKlxCode,
            BusinessUnitRef businessUnit,
            String teamName,
            String jobTitle,
            String hrRole,
            EmployeeRef manager,
            boolean active) {

        public static EmployeeSummary from(Employee e) {
            return new EmployeeSummary(
                    e.getId(),
                    e.getFullName(),
                    primaryEmail(e),
                    e.getEmployeeType(),
                    e.getInternalKlxCode(),
                    e.getExternalKlxCode(),
                    BusinessUnitRef.from(e.getPrimaryBusinessUnit()),
                    e.getTeamName(),
                    e.getJobTitle(),
                    e.getHrRole(),
                    EmployeeRef.from(e.getManager()),
                    e.isActive());
        }
    }

    public record ContractHistoryEntry(
            UUID id,
            int sourceRow,
            EmployeeType employeeType,
            String internalKlxCode,
            String externalKlxCode,
            String organization,
            String businessUnitName,
            String teamName,
            String email,
            String jobTitle,
            String hrRole,
            LocalDate entryDate,
            LocalDate internalizationDate,
            LocalDate leaveDate) {

        public static ContractHistoryEntry from(EmployeeContractHistory h) {
            return new ContractHistoryEntry(
                    h.getId(),
                    h.getSourceRow(),
                    h.getEmployeeType(),
                    h.getInternalKlxCode(),
                    h.getExternalKlxCode(),
                    h.getOrganization(),
                    h.getBusinessUnitName(),
                    h.getTeamName(),
                    h.getEmailKlx() != null ? h.getEmailKlx() : h.getEmail(),
                    h.getJobTitle(),
                    h.getHrRole(),
                    h.getEntryDate(),
                    h.getInternalizationDate(),
                    h.getLeaveDate());
        }
    }

    public record EmployeeDetail(
            UUID id,
            String personReference,
            String fullName,
            String shortName,
            EmployeeType employeeType,
            String internalKlxCode,
            String externalKlxCode,
            String organization,
            BusinessUnitRef businessUnit,
            List<BusinessUnitRef> secondaryBusinessUnits,
            String teamName,
            String otherTeam,
            String emailKlx,
            String email,
            String clientEmail,
            String profile,
            String seniority,
            String jobTitle,
            String hrRole,
            LocalDate entryDate,
            LocalDate internalizationDate,
            LocalDate leaveDate,
            EmployeeRef manager,
            String managerEmail,
            long directReportCount,
            boolean active,
            boolean invited,
            List<ContractHistoryEntry> contractHistory,
            List<SkillRef> skills,
            Instant skillsReviewedAt) {}

    /** A self-declared MySkills entry (proficiencyLevel: TRAINING, PRACTICAL, MASTER or EXPERT). */
    public record SkillRef(UUID skillId, String name, UUID categoryId, String categoryName, String proficiencyLevel) {}

    static String primaryEmail(Employee e) {
        return e.getEmailKlx() != null ? e.getEmailKlx() : e.getEmail() != null ? e.getEmail() : e.getClientEmail();
    }
}
