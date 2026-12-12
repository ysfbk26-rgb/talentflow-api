package com.talentflow_api.imports.handler;

import com.talentflow_api.ifcam.service.IfcamDirectoryStore;
import com.talentflow_api.ifcam.service.IfcamDirectoryStore.RowWrite;
import com.talentflow_api.ifcam.service.IfcamFormat;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.imports.service.ImportContext;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import com.talentflow_api.imports.service.ImportSourceHandler;
import com.talentflow_api.imports.service.RowOutcome;
import java.util.ArrayList;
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
 *
 * <p>Rows are validated as they are read, then written in batched inserts and updates so a full directory does not
 * round-trip the database once per line.
 */
@Component
public class PreviousDirectoryImportHandler implements ImportSourceHandler {

    private static final String SNAPSHOT = "previousDirectory.snapshot";
    private static final String PENDING = "previousDirectory.rows";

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
        String defaultLanguage =
                context.state("previousDirectory.language", () -> parameter("ifcam.default-language", "2"));
        Map<String, String> row = IfcamFormat.normalizePrevious(record.values(), defaultLanguage);
        context.<List<Pending>>state(PENDING, ArrayList::new)
                .add(new Pending(record.rowNumber(), record.rowNumber() - 1, row));
        return RowOutcome.unchanged("Baseline row " + externalId);
    }

    @Override
    public void complete(ImportContext context) {
        List<Pending> pending = context.state(PENDING, () -> null);
        if (pending == null || pending.isEmpty()) {
            return;
        }
        UUID snapshot = context.state(SNAPSHOT, () -> snapshotFor(context.fileName()));
        List<RowWrite> writes = new ArrayList<>(pending.size());
        for (Pending row : pending) {
            writes.add(new RowWrite(row.order(), row.values()));
        }
        Set<String> changed = store.upsertAll(snapshot, writes, "import");
        for (Pending row : pending) {
            if (changed.contains(row.values().get("ExternalId"))) {
                context.markChanged(row.rowNumber());
            }
        }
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
        List<String> values =
                jdbc.queryForList("select param_value from business_parameters where param_key = ?", String.class, key);
        return values.isEmpty() || values.getFirst() == null
                ? fallback
                : values.getFirst().strip();
    }

    private static String truncate(String value) {
        return value.length() <= 128 ? value : value.substring(value.length() - 128);
    }

    private record Pending(int rowNumber, int order, Map<String, String> values) {}
}
