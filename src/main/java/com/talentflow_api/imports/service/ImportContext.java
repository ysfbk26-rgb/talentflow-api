package com.talentflow_api.imports.service;

import com.talentflow_api.imports.domain.ImportBatch;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** Per-run state shared between the orchestrator and a stateless {@link ImportSourceHandler}. */
public final class ImportContext {

    private final ImportBatch batch;
    private final Set<String> seenKeys = new HashSet<>();
    private final Map<String, Object> state = new HashMap<>();
    private final Map<Integer, RowOutcome> outcomes = new LinkedHashMap<>();

    public ImportContext(ImportBatch batch) {
        this.batch = batch;
    }

    public ImportBatch batch() {
        return batch;
    }

    public String fileName() {
        return batch.getFileName();
    }

    public String provenance(int rowNumber) {
        String value = batch.getFileName() + " row " + rowNumber;
        return value.length() > 250 ? value.substring(value.length() - 250) : value;
    }

    /** @return false when the business key was already seen earlier in the same file */
    public boolean firstOccurrence(String businessKey) {
        return seenKeys.add(businessKey);
    }

    @SuppressWarnings("unchecked")
    public <T> T state(String key, Supplier<T> initial) {
        return (T) state.computeIfAbsent(key, ignored -> initial.get());
    }

    void record(int rowNumber, RowOutcome outcome) {
        outcomes.put(rowNumber, outcome);
    }

    /** Adds a warning to an already processed row (used by {@link ImportSourceHandler#complete}). */
    public void warn(int rowNumber, ImportDiagnosticCode code, String message, boolean dataChanged) {
        RowOutcome current = outcomes.get(rowNumber);
        if (current != null) {
            outcomes.put(rowNumber, current.withWarning(code, message, dataChanged));
        }
    }

    public void markChanged(int rowNumber) {
        RowOutcome current = outcomes.get(rowNumber);
        if (current != null) {
            outcomes.put(rowNumber, current.markChanged());
        }
    }

    Map<Integer, RowOutcome> outcomes() {
        return outcomes;
    }

    List<Integer> rowNumbers() {
        return List.copyOf(outcomes.keySet());
    }
}
