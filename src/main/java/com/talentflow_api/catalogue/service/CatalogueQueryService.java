package com.talentflow_api.catalogue.service;

import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningProvider;
import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.catalogue.repository.CourseRepository;
import com.talentflow_api.catalogue.repository.LearningPathRepository;
import com.talentflow_api.catalogue.service.CatalogueDtos.CourseDto;
import com.talentflow_api.catalogue.service.CatalogueDtos.LearningPathDto;
import com.talentflow_api.common.error.ResourceNotFoundException;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Catalogue reads, open to every authenticated role. */
@Service
@Transactional(readOnly = true)
public class CatalogueQueryService {

    public record CourseFilter(String search, ProviderCode provider, String category, Boolean active, Boolean paid) {}

    private final CourseRepository courseRepository;
    private final LearningPathRepository pathRepository;

    public CatalogueQueryService(CourseRepository courseRepository, LearningPathRepository pathRepository) {
        this.courseRepository = courseRepository;
        this.pathRepository = pathRepository;
    }

    public Page<CourseDto> courses(CourseFilter filter, Pageable pageable) {
        return courseRepository.findAll(specification(filter), pageable).map(CourseDto::from);
    }

    public CourseDto course(UUID id) {
        return courseRepository
                .findById(id)
                .map(CourseDto::from)
                .orElseThrow(() -> new ResourceNotFoundException("Course", id));
    }

    public List<LearningPathDto> learningPaths() {
        return pathRepository.findAllByOrderByPathCodeAsc().stream()
                .map(LearningPathDto::from)
                .toList();
    }

    static Specification<Course> specification(CourseFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter.search() != null && !filter.search().isBlank()) {
                String like = "%" + filter.search().strip().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), like),
                        cb.like(cb.lower(root.get("courseCode")), like),
                        cb.like(cb.lower(root.get("providerContentId")), like)));
            }
            if (filter.provider() != null) {
                Join<Course, LearningProvider> provider = root.join("provider");
                predicates.add(cb.equal(provider.get("code"), filter.provider()));
            }
            if (filter.category() != null && !filter.category().isBlank()) {
                predicates.add(cb.equal(
                        cb.lower(root.get("category")),
                        filter.category().strip().toLowerCase(Locale.ROOT)));
            }
            if (filter.active() != null) {
                predicates.add(cb.equal(root.get("active"), filter.active()));
            }
            if (filter.paid() != null) {
                predicates.add(
                        filter.paid()
                                ? cb.greaterThan(root.get("costEur"), BigDecimal.ZERO)
                                : cb.equal(root.get("costEur"), BigDecimal.ZERO));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
