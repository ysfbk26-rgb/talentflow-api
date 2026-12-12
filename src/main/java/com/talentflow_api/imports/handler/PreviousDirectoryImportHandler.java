package com.talentflow_api.imports.handler;

import com.talentflow_api.ifcam.service.IfcamDirectoryStore;
import com.talentflow_api.ifcam.service.IfcamFormat;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Previous IFCAM directory (generic_KLx_AC_PIFOR_*.csv): normalized into the 28-column schema (section 3.10 renames,
 * defaults, trimming, PIFOR token order) and upserted by ExternalId into one PREVIOUS_BASELINE snapshot per file
 * name, preserving source insertion order. Re-importing the same file changes nothing.
 */
@Component
public class PreviousDirectoryImportHandler implements ImportSourceHandler {

    private static final String SNAPSHOT = "previousDirectory.snapshot";

    private final JdbcTemplate jdbc;
    private final IfcamDirectoryStore store;

    public PreviousDirectoryImportHandler(JdbcTemplate jdbc, IfcamDirectoryStore store) {
        this.jdbc = jdbc;
        this.store = store;
    }

    @Override
    public ImportSourceType sourceType() {
        return ImportSourceType.PREVIOUS_DIRECTORY;
    }

    @Override
    public Set<String> requiredHeaders() {
        return Set.of("ExternalID", "Login", "LastName", "FirstName", "Email", "Category", "Code");
    }

    @Override
    public RowOutcome importRow(SourceRecord record, ImportContext context) {
        String externalId = record.require("ExternalID");
        if (!context.firstOccurrence(externalId)) {
            return RowOutcome.duplicate(
                    ImportDiagnosticCode.DUPLICATE_IN_FILE, "ExternalId " + externalId + " repeated in file", null);
        }
        if (record.get("Login") == null && record.get("Email") == null) {
            throw new InvalidRowException("Login and Email are both empty");
        }
        UUID snapshot = context.state(SNAPSHOT, () -> snapshotFor(context.fileName()));
        String defaultLanguage = parameter("ifcam.default-language", "2");
        Map<String, String> row = IfcamFormat.normalizePrevious(record.values(), defaultLanguage);
        boolean changed = store.upsert(snapshot, record.rowNumber() - 1, row, "import");
        return changed
                ? RowOutcome.imported("baseline row " + externalId)
                : RowOutcome.unchanged("Baseline row " + externalId);
    }

    private UUID snapshotFor(String fileName) {
        List<UUID> ids = jdbc.queryForList(
                "select id from ifcam_directory_snapshots where kind = 'PREVIOUS_BASELINE' and label = ?",
                UUID.class,
                truncate(fileName));
        if (!ids.isEmpty()) {
            jdbc.update(
                    "update ifcam_directory_snapshots set generated_at = now(), updated_at = now() where id = ?",
                    ids.getFirst());
            return ids.getFirst();
        }
        return store.createSnapshot("PREVIOUS_BASELINE", truncate(fileName), null, fileName, "import");
    }

    private String parameter(String key, String fallback) {
        List<String> v =
                jdbc.queryForList("select param_value from business_parameters where param_key = ?", String.class, key);
        return v.isEmpty() || v.getFirst() == null ? fallback : v.getFirst().strip();
    }

    private static String truncate(String v) {
        return v.length() <= 128 ? v : v.substring(v.length() - 128);
    }
}
