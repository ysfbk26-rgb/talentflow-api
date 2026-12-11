package com.talentflow_api.requests.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.organization.domain.Employee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "notifications")
@Getter
@Setter
@NoArgsConstructor
public class Notification extends AuditableEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_employee_id", nullable = false)
    private Employee recipient;

    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private AppRole recipientRole;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType notificationType;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String title;

    @Column(length = 4000)
    private String body;

    @Size(max = 64) @Column(length = 64)
    private String relatedEntityType;

    @Size(max = 64) @Column(length = 64)
    private String relatedEntityId;

    @NotBlank @Size(max = 200) @Column(nullable = false, unique = true, length = 200)
    private String eventKey;

    private Instant readAt;
}
