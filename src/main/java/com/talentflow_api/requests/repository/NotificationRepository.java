package com.talentflow_api.requests.repository;

import com.talentflow_api.requests.domain.Notification;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {
    Optional<Notification> findByEventKey(String eventKey);
}
