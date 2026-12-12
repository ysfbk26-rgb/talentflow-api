package com.talentflow_api.compliance.service;

import com.talentflow_api.compliance.domain.ComplianceStatus;
import com.talentflow_api.compliance.domain.EmployeeComplianceState;
import com.talentflow_api.compliance.domain.TrainingStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/** Pure, deterministic compliance rules from functional design sections 2.4, 2.8 and 3.6. */
public final class ComplianceRules {

    private ComplianceRules() {}

    /** One provider or supplementary evidence row, already resolved to an employee. */
    public record Evidence(boolean completed, LocalDate completionDate, LocalDate activityDate, BigDecimal progress) {}

    /** Aggregated evidence for one employee/course as of the reference date. */
    public record EvidenceSummary(boolean completed, LocalDate completionDate, BigDecimal progress) {
        public static final EvidenceSummary NONE = new EvidenceSummary(false, null, null);
    }

    /** All historical completion evidence up to the reference date counts; later evidence is ignored. */
    public static EvidenceSummary summarize(Collection<Evidence> evidence, LocalDate referenceDate) {
        boolean completed = false;
        LocalDate completionDate = null;
        BigDecimal progress = null;
        for (Evidence e : evidence) {
            if (e.completed()
                    && (e.completionDate() == null || !e.completionDate().isAfter(referenceDate))) {
                completed = true;
                if (e.completionDate() != null
                        && (completionDate == null || e.completionDate().isBefore(completionDate))) {
                    completionDate = e.completionDate();
                }
            }
            if (e.progress() != null
                    && (e.activityDate() == null || !e.activityDate().isAfter(referenceDate))
                    && (progress == null || e.progress().compareTo(progress) > 0)) {
                progress = e.progress();
            }
        }
        if (completed) {
            progress = BigDecimal.valueOf(100);
        }
        return new EvidenceSummary(completed, completionDate, progress);
    }

    /** Completed, otherwise Not Completed when strictly overdue, otherwise In Progress when progress > 0, else Not Started. */
    public static TrainingStatus trainingStatus(
            boolean completed, LocalDate targetDate, BigDecimal progress, LocalDate referenceDate) {
        if (completed) {
            return TrainingStatus.COMPLETED;
        }
        if (targetDate != null && targetDate.isBefore(referenceDate)) {
            return TrainingStatus.NOT_COMPLETED;
        }
        if (progress != null && progress.signum() > 0) {
            return TrainingStatus.IN_PROGRESS;
        }
        return TrainingStatus.NOT_STARTED;
    }

    /** Due today is At Risk, not overdue; the warning window boundary is inclusive. */
    public static ComplianceStatus deadlineCompliance(
            boolean completed, LocalDate deadline, int warningDays, LocalDate referenceDate) {
        if (completed || deadline == null) {
            return ComplianceStatus.COMPLIANT;
        }
        if (referenceDate.isAfter(deadline)) {
            return ComplianceStatus.NON_COMPLIANT;
        }
        if (!referenceDate.isBefore(deadline.minusDays(warningDays))) {
            return ComplianceStatus.AT_RISK;
        }
        return ComplianceStatus.COMPLIANT;
    }

    /** Duration above the short-course threshold uses the long window; missing duration uses the short window. */
    public static int trainingWindow(BigDecimal durationHours, BigDecimal shortMaxHours, int shortDays, int longDays) {
        return durationHours != null && durationHours.compareTo(shortMaxHours) > 0 ? longDays : shortDays;
    }

    /**
     * Non-Compliant if any known obligation is Non-Compliant; otherwise Unresolved when the primary BU is missing or
     * unsupported; otherwise At Risk, Compliant, or Not Applicable when there are no obligations.
     */
    public static EmployeeComplianceState rollUp(boolean eligibilityKnown, List<ComplianceStatus> statuses) {
        if (statuses.contains(ComplianceStatus.NON_COMPLIANT)) {
            return EmployeeComplianceState.NON_COMPLIANT;
        }
        if (!eligibilityKnown) {
            return EmployeeComplianceState.UNRESOLVED;
        }
        if (statuses.contains(ComplianceStatus.AT_RISK)) {
            return EmployeeComplianceState.AT_RISK;
        }
        return statuses.isEmpty() ? EmployeeComplianceState.NOT_APPLICABLE : EmployeeComplianceState.COMPLIANT;
    }

    public static boolean activeOn(boolean activeFlag, LocalDate entry, LocalDate leave, LocalDate referenceDate) {
        return activeFlag
                && (entry == null || !entry.isAfter(referenceDate))
                && (leave == null || leave.isAfter(referenceDate));
    }

    /** Percentage at full precision; null (N/A) when the denominator is zero. */
    public static BigDecimal rate(long numerator, long denominator) {
        if (denominator == 0) {
            return null;
        }
        return BigDecimal.valueOf(numerator)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), 10, RoundingMode.HALF_UP);
    }
}
