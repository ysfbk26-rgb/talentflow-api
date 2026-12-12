-- Step 3A: compliance engine, KPI support and editable business parameters.
-- Derived compliance columns are recalculated; audit, approval and notification history is never touched.

ALTER TABLE obligations
    ADD COLUMN sources varchar(120),
    ADD COLUMN progress_percent numeric(7,4),
    ADD COLUMN completion_date date,
    ADD COLUMN warning_window_days integer,
    ADD COLUMN target_group varchar(128);

CREATE INDEX idx_obligations_calculated ON obligations (calculated_at);

ALTER TABLE employee_compliance_statuses
    ADD COLUMN pifor_target_group varchar(128),
    ADD COLUMN pifor_rule_priority integer,
    ADD COLUMN obligation_count integer NOT NULL DEFAULT 0,
    ADD COLUMN non_compliant_count integer NOT NULL DEFAULT 0,
    ADD COLUMN at_risk_count integer NOT NULL DEFAULT 0;

ALTER TABLE business_parameters
    ADD COLUMN default_value varchar(4000),
    ADD COLUMN min_value numeric(14,4),
    ADD COLUMN max_value numeric(14,4),
    ADD COLUMN editable boolean NOT NULL DEFAULT true,
    ADD COLUMN category varchar(40) NOT NULL DEFAULT 'GENERAL';

UPDATE business_parameters SET default_value = param_value;
ALTER TABLE business_parameters ALTER COLUMN default_value SET NOT NULL;

UPDATE business_parameters SET category = 'COMPLIANCE'
WHERE param_key IN ('reference.date', 'course.short-max-hours', 'warning.training.short-days', 'warning.training.long-days',
                    'warning.certification.days', 'pifor.initial-deadline-days', 'compliance.at-risk-counts-as-compliant',
                    'compliance.zero-denominator');
UPDATE business_parameters SET category = 'REPORTING'
WHERE param_key IN ('reporting.interval.start', 'reporting.interval.end', 'display.rate-decimals', 'display.hours-decimals', 'currency');
UPDATE business_parameters SET category = 'IFCAM' WHERE param_key LIKE 'ifcam.%' OR param_key LIKE 'prm.%' OR param_key = 'movement.effective-date';
UPDATE business_parameters SET category = 'NOTIFICATION' WHERE param_key LIKE 'notification.%';

UPDATE business_parameters SET min_value = 0, max_value = 365 WHERE param_key IN ('warning.training.short-days', 'warning.training.long-days');
UPDATE business_parameters SET min_value = 0, max_value = 730 WHERE param_key = 'warning.certification.days';
UPDATE business_parameters SET min_value = 1, max_value = 365 WHERE param_key = 'pifor.initial-deadline-days';
UPDATE business_parameters SET min_value = 0, max_value = 1000 WHERE param_key = 'course.short-max-hours';
UPDATE business_parameters SET min_value = 0, max_value = 6 WHERE param_key IN ('display.rate-decimals', 'display.hours-decimals');

-- Fixed by the functional design (approval roles, output contract): readable but not editable.
UPDATE business_parameters SET editable = false
WHERE param_key IN ('compliance.at-risk-counts-as-compliant', 'compliance.zero-denominator', 'ifcam.import-name', 'ifcam.clear-password');
