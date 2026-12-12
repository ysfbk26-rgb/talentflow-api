package com.talentflow_api.ai.web;

import com.talentflow_api.ai.service.AiAssistantService;
import com.talentflow_api.ai.service.AiAssistantService.AiAnswerDto;
import com.talentflow_api.ai.service.AiAssistantService.AskRequest;
import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Grounded AI learning assistant (all roles, strictly scoped to the caller's selected role). */
@RestController
@RequestMapping("/api/v1/ai")
public class AiController {

    private final AiAssistantService assistant;
    private final CurrentUserProvider currentUserProvider;

    public AiController(AiAssistantService assistant, CurrentUserProvider currentUserProvider) {
        this.assistant = assistant;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping("/ask")
    AiAnswerDto ask(@Valid @RequestBody AskRequest body) {
        return assistant.ask(currentUserProvider.require(), body.question());
    }

    @GetMapping("/history")
    PageResponse<AiAnswerDto> history(
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        Pageable p = PageRequests.of(page, size, null);
        return assistant.history(currentUserProvider.require(), p.getPageNumber(), p.getPageSize());
    }
}
