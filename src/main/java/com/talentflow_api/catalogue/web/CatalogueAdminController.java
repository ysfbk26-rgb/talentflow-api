package com.talentflow_api.catalogue.web;

import com.talentflow_api.assignments.service.AssignmentDtos.AssignmentDto;
import com.talentflow_api.assignments.service.AssignmentService;
import com.talentflow_api.catalogue.service.CatalogueAdminService;
import com.talentflow_api.catalogue.service.CatalogueAdminService.CreateCourseRequest;
import com.talentflow_api.catalogue.service.CatalogueAdminService.UpdateCourseRequest;
import com.talentflow_api.catalogue.service.CatalogueDtos.CourseDto;
import com.talentflow_api.catalogue.service.CourseImpactService;
import com.talentflow_api.catalogue.service.CourseImpactService.CourseImpactDto;
import com.talentflow_api.common.security.CurrentUserProvider;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Catalogue writes: Training maintenance (AT10) and learner self-enrolment in free courses (AT01). */
@RestController
@RequestMapping("/api/v1/catalogue/courses")
public class CatalogueAdminController {

    private final CatalogueAdminService admin;
    private final AssignmentService assignments;
    private final CourseImpactService impact;
    private final CurrentUserProvider currentUserProvider;

    public CatalogueAdminController(
            CatalogueAdminService admin,
            AssignmentService assignments,
            CourseImpactService impact,
            CurrentUserProvider currentUserProvider) {
        this.admin = admin;
        this.assignments = assignments;
        this.impact = impact;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('TRAINING')")
    CourseDto create(@Valid @RequestBody CreateCourseRequest body) {
        return admin.create(currentUserProvider.require(), body);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('TRAINING')")
    CourseDto update(@PathVariable UUID id, @Valid @RequestBody UpdateCourseRequest body) {
        return admin.update(currentUserProvider.require(), id, body);
    }

    /** What stays in flight if the course is deactivated, for the confirm dialog. */
    @GetMapping("/{id}/impact")
    @PreAuthorize("hasRole('TRAINING')")
    CourseImpactDto impact(@PathVariable UUID id) {
        return impact.impact(id);
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasRole('TRAINING')")
    CourseDto deactivate(@PathVariable UUID id) {
        return admin.setActive(currentUserProvider.require(), id, false);
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasRole('TRAINING')")
    CourseDto activate(@PathVariable UUID id) {
        return admin.setActive(currentUserProvider.require(), id, true);
    }

    @PostMapping("/{id}/enrol")
    @ResponseStatus(HttpStatus.CREATED)
    AssignmentDto enrol(@PathVariable UUID id) {
        return assignments.selfEnrol(currentUserProvider.require(), id);
    }
}
