package com.talentflow_api.compliance.service;

import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.service.ImportCompletedEvent;
import java.util.EnumSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Keeps persisted compliance results current after imports and compliance-relevant parameter changes. */
@Component
public class ComplianceRecalculationListener {

    private static final Logger log = LoggerFactory.getLogger(ComplianceRecalculationListener.class);

    /** Imports that change employees, evidence, courses, mappings, assignments or certifications. */
    private static final Set<ImportSourceType> COMPLIANCE_SOURCES = EnumSet.of(
            ImportSourceType.HR_REGISTER,
            ImportSourceType.IFCAM_ACTIVITY,
            ImportSourceType.LINKEDIN,
            ImportSourceType.PLURALSIGHT,
            ImportSourceType.SUPPLEMENTARY_ACTIVITY,
            ImportSourceType.CERTIFICATIONS,
            ImportSourceType.CATALOGUE,
            ImportSourceType.ASSIGNMENTS,
            ImportSourceType.PIFOR_MAPPING);

    private final ComplianceEngineService engine;

    private final org.springframework.transaction.PlatformTransactionManager transactionManager;

    public ComplianceRecalculationListener(
            ComplianceEngineService engine,
            org.springframework.transaction.PlatformTransactionManager transactionManager) {
        this.engine = engine;
        this.transactionManager = transactionManager;
    }

    @EventListener
    public void onImport(ImportCompletedEvent event) {
        if (event.importedCount() == 0 || !COMPLIANCE_SOURCES.contains(event.sourceType())) {
            log.debug(
                    "Skipping compliance recompute after {} ({} rows imported)",
                    event.sourceType(),
                    event.importedCount());
            return;
        }
        try {
            engine.recompute(null);
        } catch (RuntimeException e) {
            log.warn("Compliance recalculation after import {} failed", event, e);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onParameter(BusinessParameterService.ParameterChangedEvent event) {
        if (BusinessParameterService.COMPLIANCE_KEYS.contains(event.key())) {
            engine.recompute(null);
        }
    }

    /** Validating or rejecting a certification recalculates compliance in its own transaction after commit. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCertificationDecided(com.talentflow_api.certifications.service.CertificationDecidedEvent event) {
        org.springframework.transaction.support.TransactionTemplate tx =
                new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> engine.recompute("TRAINING"));
    }

    /** A committed mandatory assignment (single or bulk) recalculates compliance in its own transaction. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMandatoryAssignments(
            com.talentflow_api.assignments.service.AssignmentService.MandatoryAssignmentsChangedEvent event) {
        org.springframework.transaction.support.TransactionTemplate tx =
                new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> engine.recompute("TRAINING"));
    }
}
