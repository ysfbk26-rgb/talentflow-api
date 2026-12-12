package com.talentflow_api.catalogue.service;

import com.talentflow_api.catalogue.domain.Course;
import com.talentflow_api.catalogue.domain.LearningPath;
import com.talentflow_api.catalogue.domain.LearningPathModule;
import com.talentflow_api.catalogue.domain.ProviderCode;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Catalogue read models. */
public final class CatalogueDtos {

    private CatalogueDtos() {}

    public record CourseDto(
            UUID id,
            String courseCode,
            ProviderCode provider,
            String providerName,
            String providerContentId,
            String title,
            String description,
            String category,
            BigDecimal durationHours,
            BigDecimal costEur,
            boolean paid,
            boolean active,
            String externalUrl,
            String urlProvenance) {

        public static CourseDto from(Course c) {
            return new CourseDto(
                    c.getId(),
                    c.getCourseCode(),
                    c.getProvider().getCode(),
                    c.getProvider().getName(),
                    c.getProviderContentId(),
                    c.getTitle(),
                    c.getDescription(),
                    c.getCategory(),
                    c.getDurationHours(),
                    c.getCostEur(),
                    c.getCostEur().signum() > 0,
                    c.isActive(),
                    c.getExternalUrl(),
                    c.getUrlProvenance());
        }
    }

    public record LearningPathModuleDto(
            UUID id, String moduleCode, int sequenceNo, boolean mandatory, CourseDto course) {

        public static LearningPathModuleDto from(LearningPathModule m) {
            return new LearningPathModuleDto(
                    m.getId(), m.getModuleCode(), m.getSequenceNo(), m.isMandatory(), CourseDto.from(m.getCourse()));
        }
    }

    public record LearningPathDto(
            UUID id, String pathCode, String name, int mandatoryModuleCount, List<LearningPathModuleDto> modules) {

        public static LearningPathDto from(LearningPath p) {
            List<LearningPathModuleDto> modules =
                    p.getModules().stream().map(LearningPathModuleDto::from).toList();
            int mandatory = (int)
                    modules.stream().filter(LearningPathModuleDto::mandatory).count();
            return new LearningPathDto(p.getId(), p.getPathCode(), p.getName(), mandatory, modules);
        }
    }
}
