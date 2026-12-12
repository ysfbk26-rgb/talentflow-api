package com.talentflow_api.organization.service;

import com.talentflow_api.compliance.service.ComplianceEngineService;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.service.ImportCompletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** A newer HR register import must not silently undo movements that were already processed once. */
@Component
public class MovementReassertListener {

    private static final Logger log = LoggerFactory.getLogger(MovementReassertListener.class);

    private final MovementService movements;
    private final ComplianceEngineService engine;

    public MovementReassertListener(MovementService movements, ComplianceEngineService engine) {
        this.movements = movements;
        this.engine = engine;
    }

    @EventListener
    @Order(0)
    public void onImport(ImportCompletedEvent event) {
        if (event.sourceType() != ImportSourceType.HR_REGISTER) {
            return;
        }
        try {
            if (movements.reassertProcessed() > 0) {
                engine.recompute(null);
            }
        } catch (RuntimeException e) {
            log.warn("Re-asserting processed movements after {} failed", event, e);
        }
    }
}
