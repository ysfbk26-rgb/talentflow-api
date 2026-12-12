package com.talentflow_api.organization.service;

import com.talentflow_api.organization.domain.BuAlias;
import com.talentflow_api.organization.domain.BusinessUnit;
import com.talentflow_api.organization.repository.BuAliasRepository;
import com.talentflow_api.organization.repository.BusinessUnitRepository;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves source BU labels to canonical business units: exact canonical name (case-insensitive) first, then the
 * documented aliases (FD section 3.9). Unknown names are never substituted.
 */
@Service
public class BusinessUnitResolver {

    private final BusinessUnitRepository businessUnitRepository;
    private final BuAliasRepository aliasRepository;

    public BusinessUnitResolver(BusinessUnitRepository businessUnitRepository, BuAliasRepository aliasRepository) {
        this.businessUnitRepository = businessUnitRepository;
        this.aliasRepository = aliasRepository;
    }

    @Transactional(readOnly = true)
    public Optional<BusinessUnit> resolve(String sourceName) {
        if (sourceName == null || sourceName.isBlank()) {
            return Optional.empty();
        }
        String name = sourceName.strip();
        return businessUnitRepository
                .findByCanonicalNameIgnoreCase(name)
                .or(() -> aliasRepository.findBySourceNameIgnoreCase(name).map(BuAlias::getBusinessUnit));
    }

    /** Splits a multi-BU value in source order (comma, semicolon or pipe separated). */
    public static List<String> splitNames(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split("[,;|]"))
                .map(String::strip)
                .filter(token -> !token.isEmpty())
                .distinct()
                .toList();
    }
}
