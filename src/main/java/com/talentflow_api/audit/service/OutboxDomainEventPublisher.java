package com.talentflow_api.audit.service;

import com.talentflow_api.audit.domain.DomainEventOutbox;
import com.talentflow_api.audit.repository.DomainEventOutboxRepository;
import com.talentflow_api.common.audit.DomainEvent;
import com.talentflow_api.common.audit.DomainEventPublisher;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class OutboxDomainEventPublisher implements DomainEventPublisher {

    private final DomainEventOutboxRepository repository;
    private final ObjectMapper objectMapper;

    public OutboxDomainEventPublisher(DomainEventOutboxRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public void publish(DomainEvent event) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("entityType", event.entityType());
        body.put("entityId", event.entityId());
        body.put("payload", event.payload());
        DomainEventOutbox row = new DomainEventOutbox();
        row.setEventType(event.type());
        row.setOccurredAt(event.occurredAt());
        row.setPayload(objectMapper.writeValueAsString(body));
        repository.save(row);
    }
}
