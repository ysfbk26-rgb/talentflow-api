package com.talentflow_api.requests.service;

import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.requests.domain.ApprovalDecision;
import com.talentflow_api.requests.domain.RequestState;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * Fixed sequential approval rules (section 2.9): Manager, then Training, then Finance only for a paid request. Every
 * applicable stage must approve; any rejection ends the request.
 */
public final class ApprovalWorkflow {

    private static final List<AppRole> FREE = List.of(AppRole.MANAGER, AppRole.TRAINING);
    private static final List<AppRole> PAID = List.of(AppRole.MANAGER, AppRole.TRAINING, AppRole.FINANCE);

    private ApprovalWorkflow() {}

    /** One recorded decision, in sequence order. */
    public record Step(int sequenceNo, AppRole role, ApprovalDecision decision) {}

    public static boolean isPaid(BigDecimal costEur) {
        return costEur != null && costEur.signum() > 0;
    }

    public static List<AppRole> requiredStages(BigDecimal costEur) {
        return isPaid(costEur) ? PAID : FREE;
    }

    /** State derived from the decision history. */
    public static RequestState derive(BigDecimal costEur, List<Step> steps) {
        List<AppRole> stages = requiredStages(costEur);
        int approved = 0;
        for (Step step : steps) {
            if (step.decision() == ApprovalDecision.REJECTED) {
                return RequestState.REJECTED;
            }
            approved++;
        }
        return approved >= stages.size() ? RequestState.APPROVED : RequestState.PENDING;
    }

    /** Role expected to act next, or null when the request is closed. */
    public static AppRole currentStage(BigDecimal costEur, List<Step> steps) {
        if (derive(costEur, steps) != RequestState.PENDING) {
            return null;
        }
        return requiredStages(costEur).get(steps.size());
    }

    /**
     * Validates that {@code actingRole} may decide now and returns the next sequence number.
     *
     * @throws DomainException 409 when the request is closed or another stage is current
     */
    public static int nextSequence(BigDecimal costEur, List<Step> steps, AppRole actingRole) {
        AppRole current = currentStage(costEur, steps);
        if (current == null) {
            throw new DomainException(
                    "request-closed", HttpStatus.CONFLICT, "The request is already " + derive(costEur, steps));
        }
        if (current != actingRole) {
            throw new DomainException(
                    "stage-not-current",
                    HttpStatus.CONFLICT,
                    "The current approval stage is " + current + "; " + actingRole + " cannot decide yet");
        }
        return steps.size() + 1;
    }

    /** Validates a seeded history row: sequence and role must follow the fixed order. */
    public static boolean validSeededStep(BigDecimal costEur, int sequenceNo, AppRole role) {
        List<AppRole> stages = requiredStages(costEur);
        return sequenceNo >= 1 && sequenceNo <= stages.size() && stages.get(sequenceNo - 1) == role;
    }
}
