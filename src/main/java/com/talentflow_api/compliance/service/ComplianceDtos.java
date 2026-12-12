package com.talentflow_api.compliance.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Step 3A compliance, learning path and KPI response contracts. */
public final class ComplianceDtos {

    private ComplianceDtos() {}

    public record EmployeeRef(UUID id, String fullName, String email, UUID businessUnitId, String businessUnitName) {}

    public record CourseRef(UUID id, String courseCode, String title, String provider, BigDecimal durationHours) {}

    public record CertificationRef(
            UUID id, String certificationCode, String name, String issuer, LocalDate expiryDate) {}

    public record ObligationDto(
            UUID id,
            EmployeeRef employee,
            String kind,
            List<String> sources,
            CourseRef course,
            CertificationRef certification,
            String piforCode,
            String targetGroup,
            LocalDate targetDate,
            Integer warningWindowDays,
            String trainingStatus,
            String complianceStatus,
            BigDecimal progressPercent,
            LocalDate completionDate,
            Boolean completedLate,
            LocalDate referenceDate,
            Instant calculatedAt) {}

    public record ModuleProgressDto(
            String moduleCode,
            int sequenceNo,
            boolean mandatory,
            CourseRef course,
            boolean completed,
            LocalDate completionDate,
            BigDecimal progressPercent) {}

    public record LearningPathProgressDto(
            UUID assignmentId,
            String assignmentCode,
            EmployeeRef employee,
            UUID learningPathId,
            String pathCode,
            String pathName,
            LocalDate assignedDate,
            LocalDate targetDate,
            int mandatoryTotal,
            int mandatoryCompleted,
            BigDecimal progressPercent,
            String status,
            boolean overdue,
            String diagnostic,
            List<ModuleProgressDto> modules) {}

    public record EmployeeComplianceSummaryDto(
            EmployeeRef employee,
            String state,
            String eligibilityDiagnostic,
            String piforTargetGroup,
            Integer piforRulePriority,
            LocalDate referenceDate,
            Instant calculatedAt,
            int obligationCount,
            Map<String, Long> obligationsByStatus,
            List<ObligationDto> obligations,
            List<LearningPathProgressDto> learningPaths) {}

    public record PiforCodeDto(String code, String courseCode, String courseTitle, Integer initialDeadlineDays) {}

    public record PiforRuleDto(
            int priority,
            String category,
            String businessUnit,
            String roleRegex,
            String targetGroup,
            List<PiforCodeDto> codes,
            long matchedActiveEmployees) {}

    public record RateDto(long numerator, long denominator, BigDecimal value) {}

    public record KpiOverviewDto(
            String scope,
            LocalDate referenceDate,
            LocalDate intervalStart,
            LocalDate intervalEnd,
            long activeHeadcount,
            Map<String, Long> employeesByState,
            RateDto employeeComplianceRate,
            Map<String, Long> obligationsByStatus,
            RateDto obligationComplianceRate,
            RateDto trainingObligationComplianceRate,
            BigDecimal observedHours,
            long missingHoursRecords,
            BigDecimal averageHours,
            long distinctCourses,
            long participations,
            long completedActivities,
            Map<String, Long> activityStatusCounts,
            long learningPathAssignments,
            long learningPathsCompleted,
            BigDecimal learningPathAverageProgress,
            Instant calculatedAt) {}

    public record BusinessUnitKpiDto(
            UUID businessUnitId,
            String businessUnitName,
            boolean unknown,
            long headcount,
            Map<String, Long> employeesByState,
            RateDto employeeComplianceRate,
            long nonCompliantEmployees,
            long atRiskEmployees,
            RateDto obligationComplianceRate,
            BigDecimal observedHours,
            BigDecimal averageHours) {}

    public record BusinessUnitKpiReportDto(
            LocalDate referenceDate,
            LocalDate intervalStart,
            LocalDate intervalEnd,
            List<BusinessUnitKpiDto> rows,
            BusinessUnitKpiDto total) {}
}
