package com.talentflow_api.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.auth.security.JwtCurrentUser;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.config.service.BusinessParameterService;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeScope;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConstellationServiceTest {

    @Test
    void brightnessTopSkillAndLevels() {
        SkillSignals.Learning rich = new SkillSignals.Learning();
        rich.completed = 2;
        rich.certifications = 1;
        rich.points.put("code", SkillSignals.SOLID_HOURS);
        rich.points.put("cloud", SkillSignals.SOLID_HOURS / 2);

        assertThat(ConstellationService.brightness(rich)).isBetween(0.3, 1.0);
        assertThat(ConstellationService.topSkill(rich)).isEqualTo("code");
        assertThat(ConstellationService.levels(rich)).containsEntry("code", 100).containsEntry("cloud", 50);

        SkillSignals.Learning empty = new SkillSignals.Learning();
        assertThat(ConstellationService.brightness(empty)).isEqualTo(0.08);
        assertThat(ConstellationService.topSkill(empty)).isNull();
        assertThat(ConstellationService.levels(empty)).isEmpty();
    }

    @Test
    void constellationEmptyPopulation() {
        SkillSignals signals = mock(SkillSignals.class);
        EmployeeAccessPolicy accessPolicy = mock(EmployeeAccessPolicy.class);
        BusinessParameterService parameters = mock(BusinessParameterService.class);
        LocalDate ref = LocalDate.of(2026, 6, 1);
        when(parameters.referenceDate()).thenReturn(ref);
        when(accessPolicy.scopeFor(org.mockito.ArgumentMatchers.any())).thenReturn(new EmployeeScope.All());
        when(signals.courses()).thenReturn(Map.of());
        when(signals.people(null)).thenReturn(List.of());
        when(signals.learning(Map.of(), null, ref)).thenReturn(Map.of());

        ConstellationService service = new ConstellationService(signals, accessPolicy, parameters);
        ConstellationService.ConstellationDto dto =
                service.constellation(new JwtCurrentUser(UUID.randomUUID(), "u@example.invalid", AppRole.TRAINING));

        assertThat(dto.scope()).isEqualTo("ORGANIZATION");
        assertThat(dto.referenceDate()).isEqualTo(ref);
        assertThat(dto.stars()).isEmpty();
        assertThat(dto.families()).isEmpty();
        assertThat(dto.skills()).hasSize(SkillTaxonomy.SKILLS.size());
    }
}
