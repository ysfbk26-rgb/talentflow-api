package com.talentflow_api.compliance.service;

import java.math.BigDecimal;
import java.util.List;

/** Learning Path progress = completed mandatory modules / total mandatory modules x 100 (section 2.17, 3.8). */
public final class LearningPathCalculator {

    private LearningPathCalculator() {}

    public record ModuleState(boolean mandatory, boolean completed, BigDecimal progress) {}

    public record Progress(
            int mandatoryTotal, int mandatoryCompleted, BigDecimal progressPercent, String status, String diagnostic) {}

    public static Progress compute(List<ModuleState> modules) {
        int total = 0;
        int done = 0;
        boolean anyActivity = false;
        for (ModuleState module : modules) {
            if (module.completed()
                    || (module.progress() != null && module.progress().signum() > 0)) {
                anyActivity = true;
            }
            if (module.mandatory()) {
                total++;
                if (module.completed()) {
                    done++;
                }
            }
        }
        if (total == 0) {
            return new Progress(0, 0, null, "NOT_APPLICABLE", "ZERO_MANDATORY_MODULES");
        }
        String status = done == total ? "COMPLETED" : anyActivity ? "IN_PROGRESS" : "NOT_STARTED";
        return new Progress(total, done, ComplianceRules.rate(done, total), status, null);
    }
}
