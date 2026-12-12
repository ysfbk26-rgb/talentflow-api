package com.talentflow_api.organization.web;

import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.organization.service.MovementService;
import com.talentflow_api.organization.service.MovementService.ApplyResult;
import com.talentflow_api.organization.service.MovementService.MovementDto;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Employee movements M000-M008 (Training only). */
@RestController
@RequestMapping("/api/v1/movements")
@PreAuthorize("hasRole('TRAINING')")
public class MovementController {

    private final MovementService movements;
    private final CurrentUserProvider currentUserProvider;

    public MovementController(MovementService movements, CurrentUserProvider currentUserProvider) {
        this.movements = movements;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    List<MovementDto> list() {
        return movements.list();
    }

    @PostMapping("/apply")
    ApplyResult apply() {
        return movements.applyDue(currentUserProvider.require().role().name());
    }
}
