package com.talentflow_api.audit.service;

import com.talentflow_api.audit.domain.AuditEvent;
import com.talentflow_api.audit.repository.AuditEventRepository;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.common.web.ProblemResponses;
import java.time.Instant;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class PersistentAuditTrail implements AuditTrail {

    private final AuditEventRepository auditEventRepository;
    private final AppUserRepository appUserRepository;
    private final CurrentUserProvider currentUserProvider;
    private final ObjectMapper objectMapper;

    public PersistentAuditTrail(
            AuditEventRepository auditEventRepository,
            AppUserRepository appUserRepository,
            CurrentUserProvider currentUserProvider,
            ObjectMapper objectMapper) {
        this.auditEventRepository = auditEventRepository;
        this.appUserRepository = appUserRepository;
        this.currentUserProvider = currentUserProvider;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public void record(AuditRecord record) {
        AuditEvent event = new AuditEvent();
        event.setOccurredAt(Instant.now());
        event.setEventType(record.eventType());
        event.setEntityType(record.entityType());
        event.setEntityId(record.entityId());
        event.setActorRole(record.actorRole());
        event.setBeforeState(toJson(record.beforeState()));
        event.setAfterState(toJson(record.afterState()));
        event.setSourceFile(record.sourceFile());
        event.setSourceRow(record.sourceRow());
        event.setMessage(record.message());
        event.setCorrelationId(MDC.get(ProblemResponses.CORRELATION_MDC_KEY));
        currentUserProvider
                .get()
                .flatMap(user -> appUserRepository.findById(user.id()))
                .ifPresent(event::setActor);
        auditEventRepository.save(event);
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        return objectMapper.writeValueAsString(value);
    }
}
