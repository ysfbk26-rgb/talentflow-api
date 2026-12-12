package com.talentflow_api.imports.service;

import com.talentflow_api.imports.domain.ImportSourceType;
import java.util.UUID;

/** Published after an import batch commits, so other modules can react without coupling to importers. */
public record ImportCompletedEvent(UUID batchId, ImportSourceType sourceType, int importedCount) {}
