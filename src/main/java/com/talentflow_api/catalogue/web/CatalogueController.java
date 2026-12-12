package com.talentflow_api.catalogue.web;

import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.catalogue.service.CatalogueDtos.CourseDto;
import com.talentflow_api.catalogue.service.CatalogueDtos.LearningPathDto;
import com.talentflow_api.catalogue.service.CatalogueQueryService;
import com.talentflow_api.catalogue.service.CatalogueQueryService.CourseFilter;
import com.talentflow_api.common.web.PageRequests;
import com.talentflow_api.common.web.PageResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Shared course catalogue and learning paths. */
@RestController
@RequestMapping("/api/v1/catalogue")
public class CatalogueController {

    private final CatalogueQueryService queryService;

    public CatalogueController(CatalogueQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping("/courses")
    PageResponse<CourseDto> courses(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) ProviderCode provider,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) Boolean paid,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return PageResponse.from(queryService.courses(
                new CourseFilter(search, provider, category, active, paid),
                PageRequests.of(page, size, Sort.by("courseCode"))));
    }

    @GetMapping("/courses/{id}")
    CourseDto course(@PathVariable UUID id) {
        return queryService.course(id);
    }

    @GetMapping("/learning-paths")
    List<LearningPathDto> learningPaths() {
        return queryService.learningPaths();
    }
}
