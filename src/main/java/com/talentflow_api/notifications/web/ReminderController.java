package com.talentflow_api.notifications.web;

import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.notifications.service.ReminderService;
import com.talentflow_api.notifications.service.ReminderService.ReminderDto;
import com.talentflow_api.notifications.service.ReminderService.ReminderRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** AT07: manager (direct reports only) or Training sends an in-app reminder; audited as REMINDER_SENT. */
@RestController
public class ReminderController {

    private final ReminderService reminders;
    private final CurrentUserProvider currentUserProvider;

    public ReminderController(ReminderService reminders, CurrentUserProvider currentUserProvider) {
        this.reminders = reminders;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping("/api/v1/employees/{id}/remind")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('MANAGER', 'TRAINING')")
    ReminderDto remind(@PathVariable UUID id, @RequestBody(required = false) ReminderRequest body) {
        return reminders.remind(currentUserProvider.require(), id, body);
    }
}
