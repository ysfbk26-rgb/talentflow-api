package com.talentflow_api.notifications.web;

import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import com.talentflow_api.notifications.service.NotificationService;
import com.talentflow_api.notifications.service.NotificationService.NotificationDto;
import com.talentflow_api.notifications.service.NotificationService.UnreadCountDto;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Notifications of the signed-in user's linked employee, filtered to the selected role. */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notifications;
    private final CurrentUserProvider currentUserProvider;

    public NotificationController(NotificationService notifications, CurrentUserProvider currentUserProvider) {
        this.notifications = notifications;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    PageResponse<NotificationDto> list(
            @RequestParam(required = false) Boolean unreadOnly,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pageable p = PageRequests.of(page, size, null);
        return notifications.list(
                currentUserProvider.require(), Boolean.TRUE.equals(unreadOnly), p.getPageNumber(), p.getPageSize());
    }

    @GetMapping("/unread-count")
    UnreadCountDto unreadCount() {
        return notifications.unreadCount(currentUserProvider.require());
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@PathVariable UUID id) {
        notifications.markRead(currentUserProvider.require(), id);
    }

    @PostMapping("/read-all")
    UnreadCountDto readAll() {
        return notifications.markAllRead(currentUserProvider.require());
    }
}
