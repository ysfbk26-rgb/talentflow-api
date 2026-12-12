package com.talentflow_api.ai.web;

import com.talentflow_api.ai.service.BriefWriter;
import com.talentflow_api.ai.service.BriefWriter.BriefDto;
import com.talentflow_api.ai.service.ForesightService;
import com.talentflow_api.ai.service.ForesightService.ActResultDto;
import com.talentflow_api.ai.service.ForesightService.ForesightDto;
import com.talentflow_api.ai.service.ForesightTimelineService;
import com.talentflow_api.ai.service.ForesightTimelineService.TimelineDto;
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
    private final ForesightTimelineService timeline;
    private final BriefWriter briefs;
    private final CurrentUserProvider currentUserProvider;

    public ForesightController(
            ForesightService foresight,
            ForesightTimelineService timeline,
            BriefWriter briefs,
            CurrentUserProvider currentUserProvider) {
        this.foresight = foresight;
        this.timeline = timeline;
        this.briefs = briefs;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    ForesightDto foresight() {
        return foresight.foresight(currentUserProvider.require());
    }

    /** Time slider: expected compliance for each day up to +90, with and without reminders sent today. */
    @GetMapping("/timeline")
    TimelineDto timeline() {
        return timeline.timeline(currentUserProvider.require());
    }

    /** Spoken brief written by the language model from the foresight facts; rule-based sentences as fallback. */
    @GetMapping("/brief")
    BriefDto brief() {
        return briefs.brief(currentUserProvider.require());
    }

    /** "Do it": reminds every employee in scope who is likely to miss, or has missed, a deadline. */
    @PostMapping("/nudge")
    @PreAuthorize("hasAnyRole('MANAGER', 'TRAINING')")
    ActResultDto nudge() {
        return foresight.nudge(currentUserProvider.require());
    }
}
