package com.talentflow_api.imports.handler;

import com.talentflow_api.catalogue.domain.ProviderCode;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import java.util.Set;
import java.util.function.Function;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Registers the four activity sources; each is a mapper plus the shared {@link LearningActivityWriter}. */
@Configuration
public class ProviderActivityImportHandlers {

    @Bean
    ImportSourceHandler ifcamActivityImportHandler(LearningActivityWriter writer) {
        return new ActivityHandler(
                ImportSourceType.IFCAM_ACTIVITY,
                ProviderActivityMappers.IFCAM_HEADERS,
                ProviderActivityMappers::ifcam,
                writer);
    }

    @Bean
    ImportSourceHandler linkedInImportHandler(LearningActivityWriter writer) {
        return new ActivityHandler(
                ImportSourceType.LINKEDIN,
                ProviderActivityMappers.LINKEDIN_HEADERS,
                ProviderActivityMappers::linkedIn,
                writer);
    }

    @Bean
    ImportSourceHandler pluralsightImportHandler(LearningActivityWriter writer) {
        return new ActivityHandler(
                ImportSourceType.PLURALSIGHT,
                ProviderActivityMappers.PLURALSIGHT_HEADERS,
                ProviderActivityMappers::pluralsight,
                writer);
    }

    @Bean
    ImportSourceHandler supplementaryActivityImportHandler(LearningActivityWriter writer) {
        return new ActivityHandler(
                ImportSourceType.SUPPLEMENTARY_ACTIVITY,
                ProviderActivityMappers.SUPPLEMENTARY_HEADERS,
                record -> ProviderActivityMappers.supplementary(
                        record,
                        ProviderCode.fromSourceLabel(record.get("Provider"))
                                .orElseThrow(() -> new InvalidRowException(
                                        ImportDiagnosticCode.UNKNOWN_PROVIDER,
                                        "Provider '" + record.get("Provider") + "' is not supported"))),
                writer);
    }

    record ActivityHandler(
            ImportSourceType sourceType,
            Set<String> requiredHeaders,
            Function<SourceRecord, ActivityData> mapper,
            LearningActivityWriter writer)
            implements ImportSourceHandler {

        @Override
        public RowOutcome importRow(SourceRecord record, ImportContext context) {
            return writer.write(mapper.apply(record), record.rowNumber(), context);
        }
    }
}
