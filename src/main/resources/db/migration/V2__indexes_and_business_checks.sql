-- Indexes that the import, compliance and reporting phases rely on,
-- plus business checks that are not expressed by the JPA enum model.

CREATE INDEX idx_employees_email_klx_ci ON employees (lower(email_klx));
CREATE INDEX idx_employees_email_ci ON employees (lower(email));
CREATE INDEX idx_employees_client_email_ci ON employees (lower(client_email));
CREATE INDEX idx_employees_manager ON employees (manager_id);
CREATE INDEX idx_employees_primary_bu_active ON employees (primary_business_unit_id, active);
CREATE INDEX idx_employees_internal_code ON employees (internal_klx_code);
CREATE INDEX idx_employees_external_code ON employees (external_klx_code);

CREATE UNIQUE INDEX uk_employee_email_aliases_email_ci ON employee_email_aliases (lower(email));
CREATE INDEX idx_learning_activities_unresolved_email_ci ON learning_activities (lower(unresolved_email));
CREATE INDEX idx_ifcam_directory_entries_mail_ci ON ifcam_directory_entries (snapshot_id, lower(mail));

CREATE INDEX idx_learning_activities_employee_date ON learning_activities (employee_id, activity_date);
CREATE INDEX idx_learning_activities_course_date ON learning_activities (course_id, activity_date);
CREATE INDEX idx_learning_activities_request ON learning_activities (request_id);
CREATE INDEX idx_learning_activities_provider_content ON learning_activities (provider_id, provider_content_id);

CREATE INDEX idx_obligations_employee_status ON obligations (employee_id, compliance_status);
CREATE INDEX idx_obligations_target_date ON obligations (target_date);
CREATE UNIQUE INDEX uk_obligations_employee_course
    ON obligations (employee_id, course_id)
    WHERE kind = 'TRAINING' AND course_id IS NOT NULL;
CREATE UNIQUE INDEX uk_obligations_employee_certification
    ON obligations (employee_id, certification_id)
    WHERE kind = 'CERTIFICATION' AND certification_id IS NOT NULL;

CREATE INDEX idx_training_requests_employee_state_date ON training_requests (employee_id, state, request_date);
CREATE INDEX idx_training_assignments_employee_course ON training_assignments (employee_id, course_id, assignment_type);
CREATE INDEX idx_training_assignments_target ON training_assignments (target_date);
CREATE INDEX idx_certifications_employee_expiry ON certifications (employee_id, expiry_date);
CREATE INDEX idx_notifications_recipient_created ON notifications (recipient_employee_id, created_at);
CREATE INDEX idx_audit_events_entity ON audit_events (entity_type, entity_id, occurred_at);
CREATE INDEX idx_audit_events_occurred ON audit_events (occurred_at);
CREATE INDEX idx_import_batches_source_hash ON import_batches (source_type, content_sha256);
CREATE INDEX idx_import_rows_disposition ON import_rows (batch_id, disposition);
CREATE INDEX idx_employee_movements_effective ON employee_movements (effective_date);
CREATE INDEX idx_courses_active_category ON courses (active, category);
CREATE INDEX idx_domain_event_outbox_unpublished ON domain_event_outbox (occurred_at) WHERE published_at IS NULL;

ALTER TABLE employees
    ADD CONSTRAINT ck_employees_not_self_manager CHECK (manager_id IS NULL OR manager_id <> id);

ALTER TABLE training_assignments
    ADD CONSTRAINT ck_training_assignments_mandatory_target
        CHECK (assignment_type <> 'MANDATORY' OR target_date IS NOT NULL);

ALTER TABLE training_assignments
    ADD CONSTRAINT ck_training_assignments_recommendation_response
        CHECK (recommendation_response IS NULL OR assignment_type = 'RECOMMENDATION');

ALTER TABLE training_requests
    ADD CONSTRAINT ck_training_requests_subject
        CHECK (course_id IS NOT NULL OR certification_id IS NOT NULL);

ALTER TABLE training_requests
    ADD CONSTRAINT ck_training_requests_cost CHECK (cost_eur >= 0);

ALTER TABLE courses
    ADD CONSTRAINT ck_courses_cost CHECK (cost_eur >= 0);

ALTER TABLE courses
    ADD CONSTRAINT ck_courses_active_url CHECK (active = false OR external_url IS NOT NULL);

ALTER TABLE certifications
    ADD CONSTRAINT ck_certifications_dates CHECK (expiry_date >= obtained_date);

ALTER TABLE certifications
    ADD CONSTRAINT ck_certifications_cost CHECK (cost_eur >= 0);

ALTER TABLE learning_activities
    ADD CONSTRAINT ck_learning_activities_progress
        CHECK (progress_percent IS NULL OR (progress_percent >= 0 AND progress_percent <= 100));
