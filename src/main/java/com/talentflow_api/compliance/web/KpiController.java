package com.talentflow_api.compliance.web;

import com.talentflow_api.common.security.CurrentUserProvider;
import com.talentflow_api.compliance.service.ComplianceDtos.BusinessUnitKpiReportDto;
import com.talentflow_api.compliance.service.ComplianceDtos.KpiOverviewDto;
import com.talentflow_api.compliance.service.KpiService;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** KPI dashboards; every value comes from {@link KpiService}. */
@RestController
@RequestMapping("/api/v1/kpis")
public class KpiController {

    private final KpiService kpis;
    private final CurrentUserProvider currentUserProvider;

    public KpiController(KpiService kpis, CurrentUserProvider currentUserProvider) {
        this.kpis = kpis;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/overview")
    KpiOverviewDto overview(@RequestParam(required = false) UUID businessUnitId) {
        return kpis.overview(currentUserProvider.require(), businessUnitId);
    }

    @GetMapping("/by-business-unit")
    @PreAuthorize("hasAnyRole('TRAINING', 'FINANCE')")
    BusinessUnitKpiReportDto byBusinessUnit() {
        return kpis.byBusinessUnit();
    }
}
