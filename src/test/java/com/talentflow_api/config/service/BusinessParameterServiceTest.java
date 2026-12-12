package com.talentflow_api.config.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.config.service.BusinessParameterService.ParameterDto;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class BusinessParameterServiceTest {

    private static ParameterDto p(String type, Integer min, Integer max) {
        return new ParameterDto(
                "k",
                "1",
                "1",
                type,
                "d",
                "C",
                min == null ? null : BigDecimal.valueOf(min),
                max == null ? null : BigDecimal.valueOf(max),
                true,
                false,
                null,
                null);
    }

    @Test
    void normalizesAndValidatesTypes() {
        assertThat(BusinessParameterService.normalize(p("DATE", null, null), " 2026-12-11 "))
                .isEqualTo("2026-12-11");
        assertThat(BusinessParameterService.normalize(p("INTEGER", 0, 365), "30"))
                .isEqualTo("30");
        assertThat(BusinessParameterService.normalize(p("DECIMAL", 0, 1000), "20.50"))
                .isEqualTo("20.5");
        assertThat(BusinessParameterService.normalize(p("BOOLEAN", null, null), "TRUE"))
                .isEqualTo("true");
        assertThatThrownBy(() -> BusinessParameterService.normalize(p("DATE", null, null), "10/12/2026"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> BusinessParameterService.normalize(p("INTEGER", 0, 365), "400"))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("at most 365");
        assertThatThrownBy(() -> BusinessParameterService.normalize(p("INTEGER", 0, 365), "-1"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> BusinessParameterService.normalize(p("INTEGER", 0, 365), "abc"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> BusinessParameterService.normalize(p("TEXT", null, null), " "))
                .isInstanceOf(DomainException.class);
    }
}
