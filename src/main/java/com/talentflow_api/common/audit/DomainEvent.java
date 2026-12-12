package com.talentflow_api.common.audit;

import java.time.Instant;
import java.util.Map;

public interface DomainEvent {

    String type();

    Instant occurredAt();

    String entityType();

    String entityId();

    Map<String, Object> payload();
}
