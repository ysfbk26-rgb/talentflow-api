package com.talentflow_api.notifications.service;

import com.talentflow_api.common.audit.AuditRecord;
import com.talentflow_api.common.audit.AuditTrail;
import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.notifications.service.NotificationService.NewNotification;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.requests.domain.NotificationType;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manager / Training in-app reminders to an employee about overdue or at-risk obligations (AT07). */
@Service
public class ReminderService {

    public record ReminderRequest(String message) {}

    public record ReminderDto(
            UUID notificationId,
            UUID employeeId,
            String employeeName,
            String message,
            long nonCompliantObligations,
            long atRiskObligations,
            String sentByRole,
            Instant sentAt) {}

    private final JdbcTemplate jdbc;
    private final EmployeeRepository employees;
    private final EmployeeIdentityResolver identityResolver;
    private final NotificationService notifications;
    private final AuditTrail auditTrail;
    private final Clock clock;

    public ReminderService(
            JdbcTemplate jdbc,
            EmployeeRepository employees,
            EmployeeIdentityResolver identityResolver,
            NotificationService notifications,
            AuditTrail auditTrail,
            Clock clock) {
        this.jdbc = jdbc;
        this.employees = employees;
        this.identityResolver = identityResolver;
        this.notifications = notifications;
        this.auditTrail = auditTrail;
        this.clock = clock;
    }

    @Transactional
    public ReminderDto remind(CurrentUser user, UUID employeeId, ReminderRequest body) {
        if (user.role() != AppRole.MANAGER && user.role() != AppRole.TRAINING) {
            throw forbidden("Only managers and Training can send reminders");
        }
        Employee target =
                employees.findById(employeeId).orElseThrow(() -> new ResourceNotFoundException("Employee", employeeId));
        if (user.role() == AppRole.MANAGER) {
            Employee manager = identityResolver
                    .findUnique(user.email())
                    .orElseThrow(() -> forbidden("Your account is not linked to an employee record"));
            if (target.getManager() == null
                    || !manager.getId().equals(target.getManager().getId())) {
                throw forbidden("Managers can only remind their direct reports");
            }
        }
        Map<String, Object> counts = jdbc.queryForMap(
                "select count(*) filter (where compliance_status = 'NON_COMPLIANT') as nc,"
                        + " count(*) filter (where compliance_status = 'AT_RISK') as ar"
                        + " from obligations where employee_id = ?",
                employeeId);
        long nonCompliant = ((Number) counts.get("nc")).longValue();
        long atRisk = ((Number) counts.get("ar")).longValue();
        String message =
                body == null || body.message() == null || body.message().isBlank()
                        ? defaultMessage(nonCompliant, atRisk)
                        : body.message().strip();
        if (message.length() > 2000) {
            message = message.substring(0, 2000);
        }
        String eventKey = "REMINDER:" + employeeId + ":" + UUID.randomUUID();
        String from = user.role() == AppRole.MANAGER ? "your manager" : "the Training team";
        notifications.notify(new NewNotification(
                target.getId(),
                null,
                NotificationType.REMINDER,
                "Learning reminder from " + from,
                message,
                "Employee",
                target.getId().toString(),
                eventKey));
        UUID notificationId =
                jdbc.queryForObject("select id from notifications where event_key = ?", UUID.class, eventKey);
        Map<String, Object> after = new HashMap<>();
        after.put("notificationId", notificationId.toString());
        after.put("message", message);
        after.put("nonCompliantObligations", nonCompliant);
        after.put("atRiskObligations", atRisk);
        auditTrail.record(new AuditRecord(
                "REMINDER_SENT",
                "Employee",
                target.getId().toString(),
                user.role().name(),
                null,
                after,
                null,
                null,
                user.role() + " reminder sent to " + target.getFullName()));
        return new ReminderDto(
                notificationId,
                target.getId(),
                target.getFullName(),
                message,
                nonCompliant,
                atRisk,
                user.role().name(),
                Instant.now(clock));
    }

    static String defaultMessage(long nonCompliant, long atRisk) {
        if (nonCompliant == 0 && atRisk == 0) {
            return "Friendly reminder to keep your mandatory learning up to date in the KLX Learning Hub.";
        }
        return "Reminder: you have " + nonCompliant + " overdue (non-compliant) and " + atRisk
                + " at-risk mandatory learning obligation(s). Please complete them before their target dates.";
    }

    private static DomainException forbidden(String message) {
        return new DomainException("not-allowed", HttpStatus.FORBIDDEN, message);
    }
}
