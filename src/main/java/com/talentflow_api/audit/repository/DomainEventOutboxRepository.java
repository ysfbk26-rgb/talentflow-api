package com.talentflow_api.audit.repository;

import com.talentflow_api.audit.domain.DomainEventOutbox;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DomainEventOutboxRepository extends JpaRepository<DomainEventOutbox, UUID> {
    List<DomainEventOutbox> findByPublishedAtIsNullOrderByOccurredAtAsc();
}
