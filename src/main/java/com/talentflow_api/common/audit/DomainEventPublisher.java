package com.talentflow_api.common.audit;

public interface DomainEventPublisher {

    void publish(DomainEvent event);
}
