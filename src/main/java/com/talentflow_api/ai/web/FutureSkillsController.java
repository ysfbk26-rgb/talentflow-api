package com.talentflow_api.ai.web;

import com.talentflow_api.ai.service.CareerPathService;
import com.talentflow_api.ai.service.CareerPathService.CareerPathDto;
import com.talentflow_api.ai.service.CareerPathService.CareerPathRequest;
import com.talentflow_api.ai.service.CareerPathService.SendResultDto;
import com.talentflow_api.ai.service.CareerPathService.StartDto;
import com.talentflow_api.ai.service.ConstellationService;
import com.talentflow_api.ai.service.ConstellationService.ConstellationDto;
import com.talentflow_api.common.security.CurrentUserProvider;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Future mode: the skill constellation and AI-written career paths (role-scoped like the dashboards). */
@RestController
@RequestMapping("/api/v1/ai")
public class FutureSkillsController {

    private final ConstellationService constellation;
    private final CareerPathService careerPath;
    private final CurrentUserProvider currentUserProvider;

    public FutureSkillsController(
            ConstellationService constellation, CareerPathService careerPath, CurrentUserProvider currentUserProvider) {
        this.constellation = constellation;
        this.careerPath = careerPath;
        this.currentUserProvider = currentUserProvider;
    }

    /** Every active employee as a star; people outside the caller's scope stay anonymous. */
    @GetMapping("/constellation")
    ConstellationDto constellation() {
        return constellation.constellation(currentUserProvider.require());
    }

    /** Who a path would be for and goals that fit their job. Defaults to the caller. */
    @GetMapping("/career-path/start")
    StartDto start(@RequestParam(required = false) UUID employeeId) {
        return careerPath.start(currentUserProvider.require(), employeeId);
    }

    /** Turns a goal in plain words into a personal route through the catalogue. */
    @PostMapping("/career-path")
    CareerPathDto plan(@RequestBody CareerPathRequest request) {
        return careerPath.plan(currentUserProvider.require(), request);
    }

    /** Sends the route to the person's in-app inbox. */
    @PostMapping("/career-path/send")
    SendResultDto send(@RequestBody CareerPathRequest request) {
        return careerPath.send(currentUserProvider.require(), request);
    }
}
