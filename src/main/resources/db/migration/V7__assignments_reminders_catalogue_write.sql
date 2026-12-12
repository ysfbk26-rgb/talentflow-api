-- Step 4: interactive assignments, reminders and catalogue maintenance. Additive only; no column changes were needed
-- (training_assignments already models MANDATORY / RECOMMENDATION / VOLUNTARY and recommendation responses).
CREATE INDEX IF NOT EXISTS idx_training_assignments_course ON training_assignments (course_id, assignment_type);
CREATE INDEX IF NOT EXISTS idx_training_assignments_pending_recommendation
    ON training_assignments (employee_id) WHERE assignment_type = 'RECOMMENDATION';
