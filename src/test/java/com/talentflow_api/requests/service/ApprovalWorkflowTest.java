package com.talentflow_api.requests.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.requests.domain.ApprovalDecision;
import com.talentflow_api.requests.domain.RequestState;
import com.talentflow_api.requests.service.ApprovalWorkflow.Step;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ApprovalWorkflowTest {

    private static final BigDecimal FREE = BigDecimal.ZERO;
    private static final BigDecimal PAID = new BigDecimal("150.00");

    private static List<Step> run(BigDecimal cost, AppRole... approvers) {
        List<Step> steps = new ArrayList<>();
        for (AppRole role : approvers) {
            int seq = ApprovalWorkflow.nextSequence(cost, steps, role);
            steps.add(new Step(seq, role, ApprovalDecision.APPROVED));
        }
        return steps;
    }

    @Test
    void freeRequestNeedsManagerThenTraining() {
        assertThat(ApprovalWorkflow.requiredStages(FREE)).containsExactly(AppRole.MANAGER, AppRole.TRAINING);
        assertThat(ApprovalWorkflow.currentStage(FREE, List.of())).isEqualTo(AppRole.MANAGER);
        List<Step> steps = run(FREE, AppRole.MANAGER);
        assertThat(ApprovalWorkflow.derive(FREE, steps)).isEqualTo(RequestState.PENDING);
        assertThat(ApprovalWorkflow.currentStage(FREE, steps)).isEqualTo(AppRole.TRAINING);
        steps = run(FREE, AppRole.MANAGER, AppRole.TRAINING);
        assertThat(ApprovalWorkflow.derive(FREE, steps)).isEqualTo(RequestState.APPROVED);
        assertThat(ApprovalWorkflow.currentStage(FREE, steps)).isNull();
    }

    @Test
    void paidRequestNeedsFinanceLast() {
        List<Step> steps = run(PAID, AppRole.MANAGER, AppRole.TRAINING);
        assertThat(ApprovalWorkflow.derive(PAID, steps)).isEqualTo(RequestState.PENDING);
        assertThat(ApprovalWorkflow.currentStage(PAID, steps)).isEqualTo(AppRole.FINANCE);
        steps = run(PAID, AppRole.MANAGER, AppRole.TRAINING, AppRole.FINANCE);
        assertThat(ApprovalWorkflow.derive(PAID, steps)).isEqualTo(RequestState.APPROVED);
    }

    @Test
    void rejectionEndsTheRequestImmediately() {
        List<Step> steps = List.of(new Step(1, AppRole.MANAGER, ApprovalDecision.REJECTED));
        assertThat(ApprovalWorkflow.derive(PAID, steps)).isEqualTo(RequestState.REJECTED);
        assertThat(ApprovalWorkflow.currentStage(PAID, steps)).isNull();
        assertThatThrownBy(() -> ApprovalWorkflow.nextSequence(PAID, steps, AppRole.TRAINING))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("REJECTED");
    }

    @Test
    void outOfOrderDecisionsAreRefused() {
        assertThatThrownBy(() -> ApprovalWorkflow.nextSequence(PAID, List.of(), AppRole.FINANCE))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("MANAGER");
        List<Step> afterManager = run(PAID, AppRole.MANAGER);
        assertThatThrownBy(() -> ApprovalWorkflow.nextSequence(PAID, afterManager, AppRole.FINANCE))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("TRAINING");
        assertThatThrownBy(() -> ApprovalWorkflow.nextSequence(FREE, run(FREE, AppRole.MANAGER), AppRole.FINANCE))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> ApprovalWorkflow.nextSequence(
                        FREE, run(FREE, AppRole.MANAGER, AppRole.TRAINING), AppRole.FINANCE))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("APPROVED");
    }

    @Test
    void seededStepsMustFollowTheFixedOrder() {
        assertThat(ApprovalWorkflow.validSeededStep(PAID, 3, AppRole.FINANCE)).isTrue();
        assertThat(ApprovalWorkflow.validSeededStep(FREE, 3, AppRole.FINANCE)).isFalse();
        assertThat(ApprovalWorkflow.validSeededStep(PAID, 1, AppRole.TRAINING)).isFalse();
    }
}
