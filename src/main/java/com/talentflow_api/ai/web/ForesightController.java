package com.talentflow_api.ai.web;

import com.talentflow_api.ai.service.ForesightService;
import com.talentflow_api.ai.service.ForesightService.ActResultDto;
import com.talentflow_api.ai.service.ForesightService.ForesightDto;
import com.talentflow_api.common.security.CurrentUserProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Future mode: next best action, predictive "likely to miss" risk and an executive pulse (role-scoped). */
@RestController
@RequestMapping("/api/v1/ai/foresight")
public class ForesightController {

    private final ForesightService foresight;
    private final CurrentUserProvider currentUserProvider;

    public ForesightController(ForesightService foresight, CurrentUserProvider currentUserProvider) {
        this.foresight = foresight;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    ForesightDto foresight() {
        return foresight.foresight(currentUserProvider.require());
    }

    /** "Do it": reminds every employee in scope who is likely to miss, or has missed, a deadline. */
    @PostMapping("/nudge")
    @PreAuthorize("hasAnyRole('MANAGER', 'TRAINING')")
    ActResultDto nudge() {
        return foresight.nudge(currentUserProvider.require());
    }
}
