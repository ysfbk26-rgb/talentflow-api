-- Step 3B: free-text request subject, decision comments, certification rejection reason, query indexes.
ALTER TABLE training_requests ADD COLUMN IF NOT EXISTS title character varying(250);
ALTER TABLE training_requests DROP CONSTRAINT IF EXISTS ck_training_requests_subject;
ALTER TABLE training_requests
    ADD CONSTRAINT ck_training_requests_subject
        CHECK (course_id IS NOT NULL OR certification_id IS NOT NULL OR title IS NOT NULL);

ALTER TABLE training_approvals ADD COLUMN IF NOT EXISTS decision_comment character varying(1000);
ALTER TABLE training_approvals ADD COLUMN IF NOT EXISTS decided_at timestamp(6) with time zone;

ALTER TABLE certifications ADD COLUMN IF NOT EXISTS rejection_reason character varying(1000);

CREATE INDEX IF NOT EXISTS idx_training_requests_state_date ON training_requests (state, request_date);
CREATE INDEX IF NOT EXISTS idx_certifications_state ON certifications (validation_state);
CREATE INDEX IF NOT EXISTS idx_notifications_recipient_unread ON notifications (recipient_employee_id) WHERE read_at IS NULL;
