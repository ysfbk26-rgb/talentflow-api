-- Step 3C: immutable IFCAM identity on the employee, movement processing notes, sync run counters,
-- grounded AI interaction metadata and query indexes. Additive only.
ALTER TABLE employees ADD COLUMN ifcam_external_id varchar(250);
CREATE UNIQUE INDEX uk_employees_ifcam_external_id ON employees (ifcam_external_id) WHERE ifcam_external_id IS NOT NULL;

ALTER TABLE employee_movements ADD COLUMN process_message varchar(2000);

ALTER TABLE ifcam_sync_runs
    ADD COLUMN total_rows integer NOT NULL DEFAULT 0,
    ADD COLUMN added_count integer NOT NULL DEFAULT 0,
    ADD COLUMN removed_count integer NOT NULL DEFAULT 0,
    ADD COLUMN modified_count integer NOT NULL DEFAULT 0,
    ADD COLUMN modified_records integer NOT NULL DEFAULT 0,
    ADD COLUMN unchanged_count integer NOT NULL DEFAULT 0,
    ADD COLUMN exception_count integer NOT NULL DEFAULT 0,
    ADD COLUMN message varchar(2000);

ALTER TABLE ai_interactions
    ADD COLUMN intent varchar(64),
    ADD COLUMN citations jsonb;

CREATE INDEX idx_ifcam_change_lines_run ON ifcam_change_lines (sync_run_id, sort_order);
CREATE INDEX idx_ifcam_exceptions_run ON ifcam_processing_exceptions (sync_run_id);
CREATE INDEX idx_ifcam_sync_runs_started ON ifcam_sync_runs (started_at);
CREATE INDEX idx_audit_events_type ON audit_events (event_type, occurred_at);
CREATE INDEX idx_ai_interactions_user ON ai_interactions (user_id, role_code, created_at);
