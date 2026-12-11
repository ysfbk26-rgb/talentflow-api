-- Reference data required before any import: roles, providers, the IFCAM structure
-- workbook, BU aliases, PIFOR target groups and applicability rules, the synthetic
-- PIFOR-to-course crosswalk, the fixed approval sequence, and the section 3.4 defaults.
-- People, catalogue rows and provider activity are loaded by later phases.

DO $$
DECLARE
    ts timestamp(6) with time zone := timestamp with time zone '2026-12-11 00:00:00+00';
BEGIN
    INSERT INTO roles (id, code, description, created_at, created_by, updated_at, updated_by)
    VALUES
        (gen_random_uuid(), 'EMPLOYEE', 'Own profile, catalogue, requests and certification registration', ts, 'system', ts, 'system'),
        (gen_random_uuid(), 'MANAGER', 'Direct reports, recommendations, mandatory assignments, approvals and reminders', ts, 'system', ts, 'system'),
        (gen_random_uuid(), 'TRAINING', 'Organization-wide configuration, catalogue, validation, reporting and IFCAM', ts, 'system', ts, 'system'),
        (gen_random_uuid(), 'FINANCE', 'Paid approval stage only', ts, 'system', ts, 'system');

    INSERT INTO learning_providers (id, code, name, created_at, created_by, updated_at, updated_by)
    VALUES
        (gen_random_uuid(), 'IFCAM', 'IFCAM', ts, 'system', ts, 'system'),
        (gen_random_uuid(), 'LINKEDIN', 'LinkedIn Learning', ts, 'system', ts, 'system'),
        (gen_random_uuid(), 'PLURALSIGHT', 'Pluralsight', ts, 'system', ts, 'system');

    INSERT INTO approval_stages (id, sequence_no, role_code, paid_only, created_at, created_by, updated_at, updated_by)
    VALUES
        (gen_random_uuid(), 1, 'MANAGER', false, ts, 'system', ts, 'system'),
        (gen_random_uuid(), 2, 'TRAINING', false, ts, 'system', ts, 'system'),
        (gen_random_uuid(), 3, 'FINANCE', true, ts, 'system', ts, 'system');

    INSERT INTO business_parameters (id, param_key, param_value, value_type, description, created_at, created_by, updated_at, updated_by)
    VALUES
    (gen_random_uuid(), 'reference.date', '2026-12-10', 'DATE', 'Baseline reference date (10 December 2026).', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'reporting.interval.start', '2026-01-01', 'DATE', 'Start of the default reporting interval.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'reporting.interval.end', '2026-12-10', 'DATE', 'End of the default reporting interval, bounded by provider coverage.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'movement.effective-date', '2026-12-02', 'DATE', 'Effective date of the nine supplied movement fixtures.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'course.short-max-hours', '20', 'DECIMAL', 'Duration at or below this many hours uses the short warning window. Missing duration uses that window.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'warning.training.short-days', '15', 'INTEGER', 'Inclusive warning window for short courses.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'warning.training.long-days', '30', 'INTEGER', 'Inclusive warning window for courses above the short-course threshold.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'warning.certification.days', '60', 'INTEGER', 'Inclusive warning window before certification expiry.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'currency', 'EUR', 'TEXT', 'Currency for costs and requests.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'compliance.at-risk-counts-as-compliant', 'true', 'BOOLEAN', 'At Risk counts in compliance numerators and is shown separately in the status breakdown.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'compliance.zero-denominator', 'N/A', 'TEXT', 'Displayed result when a rate denominator is zero.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'display.rate-decimals', '2', 'INTEGER', 'Display precision for rates. Calculation stays at full precision.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'display.hours-decimals', '4', 'INTEGER', 'Display precision for hours.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'ifcam.default-language', '2', 'TEXT', 'Default IFCAM language for a new employee or a blank or invalid existing value. 2 is English.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'ifcam.domain-external-id', '462', 'TEXT', 'Domain assigned to new directory records.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'ifcam.new-external-id-prefix', 'NEW-', 'TEXT', 'Prefix for a generated ExternalId.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'ifcam.default-profile', 'Apprenant', 'TEXT', 'Profile used when an existing profile is empty.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'ifcam.import-name', 'Generic', 'TEXT', 'Fixed ImportName written on every exported row.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'ifcam.default-presence', '1', 'TEXT', 'Presence written for a new directory record.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'ifcam.clear-password', 'true', 'BOOLEAN', 'PasswordClear is cleared on every exported row.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'pifor.initial-deadline-days', '30', 'INTEGER', 'Days added when a PIFOR obligation has no registration end date.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'notification.retrospective-on-first-load', 'false', 'BOOLEAN', 'The first load establishes state and does not emit retrospective notifications.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'prm.fallback.full-name', 'Pedro Almeida Luar', 'TEXT', 'Directory-only PRM fallback. This reference grants no direct-report permission.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'prm.fallback.email', 'pedro.almeida.luar.00030@example.invalid', 'TEXT', 'Email of the PRM fallback.', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'prm.fallback.external-id', 'I9000035', 'TEXT', 'Directory ExternalId of the PRM fallback.', ts, 'system', ts, 'system');

    INSERT INTO business_units (id, canonical_name, ifcam_structure_external_id, supported, created_at, created_by, updated_at, updated_by)
    VALUES
    (gen_random_uuid(), 'AZQORE', 'KLx_AZQORE', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'CAA', 'KLx_CAA', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'One Shot', 'KLx_OneShot', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'CACEIS', 'KLx_CACEIS', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'CACIB', 'KLx_CACIB', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'CAGIP', 'KLx_CAGIP', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'CAIWM', 'KLx_CAIWM', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'CALF', 'KLx_CALF', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'CAMCA', 'KLx_CAMCA', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'CAPF&M', 'KLx_CAPFM', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'CAPS', 'KLx_CAPS', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'Doxallia', 'KLx_DOXALLIA', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'LCL', 'KLx_LCL', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'Business Development', 'KLx_OFFRE', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'Corporate Services', 'KLx_Support', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'B4B', 'KLx_B4B', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'Degroof- Petercam', 'KLx_DEGROOF', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'DOXIO', 'KLx_DOXIO', true, ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'Expertise Development', 'KLx_EXP', true, ts, 'system', ts, 'system');

    INSERT INTO bu_aliases (id, source_name, business_unit_id, created_at, created_by, updated_at, updated_by)
    SELECT gen_random_uuid(), x.source_name, bu.id, ts, 'system', ts, 'system'
    FROM (VALUES
        ('AZQORE BPO', 'AZQORE'),
        ('CAIWE Client Data', 'CAIWM'),
        ('CAA - OneShot', 'One Shot')
    ) AS x(source_name, canonical_name)
    JOIN business_units bu ON bu.canonical_name = x.canonical_name;

    INSERT INTO pifor_codes (id, code, created_at, created_by, updated_at, updated_by)
    VALUES
    (gen_random_uuid(), 'GRCIN1', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GRCOQ1', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GRETH1', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GRFCY1', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GRFRE1', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GRGDP1', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GRLCI1', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GRLUC1', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GRLUC2', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GRM36A', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GROFA3', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GROFA4', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'GRTASA', ts, 'system', ts, 'system');

    INSERT INTO pifor_target_groups (id, category, name, created_at, created_by, updated_at, updated_by)
    VALUES
    (gen_random_uuid(), 'KLx_Int', 'Operational (w/o CACIB)', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'KLx_Int', 'Operational CACIB', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'KLx_Int', 'PRM CACIB', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'KLx_Int', 'CS-All', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'KLx_Int', 'HeadOf+PRM+Sourcing+Facilities+Procurement', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'KLx_Int', 'CS - Risk (HeadOf)', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'KLx_Int', 'CS - Risk (Assistant)', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'KLx_Ext', 'KLx-ext (W/o CACIB)', ts, 'system', ts, 'system'),
    (gen_random_uuid(), 'KLx_Ext', 'KLx-ext CACIB', ts, 'system', ts, 'system');

    INSERT INTO pifor_target_group_codes (id, target_group_id, pifor_code_id, sort_order)
    SELECT gen_random_uuid(), g.id, c.id, x.sort_order
    FROM (VALUES
    ('Operational (w/o CACIB)', 'GRCOQ1', 1),
    ('Operational (w/o CACIB)', 'GRETH1', 2),
    ('Operational (w/o CACIB)', 'GRFCY1', 3),
    ('Operational (w/o CACIB)', 'GRFRE1', 4),
    ('Operational (w/o CACIB)', 'GRGDP1', 5),
    ('Operational (w/o CACIB)', 'GRLCI1', 6),
    ('Operational (w/o CACIB)', 'GRLUC1', 7),
    ('Operational (w/o CACIB)', 'GRM36A', 8),
    ('Operational (w/o CACIB)', 'GROFA4', 9),
    ('Operational (w/o CACIB)', 'GRTASA', 10),
    ('Operational CACIB', 'GRCOQ1', 1),
    ('Operational CACIB', 'GRETH1', 2),
    ('Operational CACIB', 'GRFCY1', 3),
    ('Operational CACIB', 'GRFRE1', 4),
    ('Operational CACIB', 'GRGDP1', 5),
    ('Operational CACIB', 'GRLCI1', 6),
    ('Operational CACIB', 'GRLUC1', 7),
    ('Operational CACIB', 'GRM36A', 8),
    ('Operational CACIB', 'GRTASA', 9),
    ('PRM CACIB', 'GRCIN1', 1),
    ('PRM CACIB', 'GRCOQ1', 2),
    ('PRM CACIB', 'GRETH1', 3),
    ('PRM CACIB', 'GRFCY1', 4),
    ('PRM CACIB', 'GRFRE1', 5),
    ('PRM CACIB', 'GRGDP1', 6),
    ('PRM CACIB', 'GRLCI1', 7),
    ('PRM CACIB', 'GRLUC1', 8),
    ('PRM CACIB', 'GRLUC2', 9),
    ('PRM CACIB', 'GRM36A', 10),
    ('PRM CACIB', 'GRTASA', 11),
    ('CS-All', 'GRCIN1', 1),
    ('CS-All', 'GRCOQ1', 2),
    ('CS-All', 'GRETH1', 3),
    ('CS-All', 'GRFCY1', 4),
    ('CS-All', 'GRFRE1', 5),
    ('CS-All', 'GRGDP1', 6),
    ('CS-All', 'GRLCI1', 7),
    ('CS-All', 'GRLUC1', 8),
    ('CS-All', 'GRM36A', 9),
    ('CS-All', 'GROFA4', 10),
    ('CS-All', 'GRTASA', 11),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRCIN1', 1),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRCOQ1', 2),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRETH1', 3),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRFCY1', 4),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRFRE1', 5),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRGDP1', 6),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRLCI1', 7),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRLUC1', 8),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRLUC2', 9),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRM36A', 10),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GROFA4', 11),
    ('HeadOf+PRM+Sourcing+Facilities+Procurement', 'GRTASA', 12),
    ('CS - Risk (HeadOf)', 'GRCIN1', 1),
    ('CS - Risk (HeadOf)', 'GRCOQ1', 2),
    ('CS - Risk (HeadOf)', 'GRETH1', 3),
    ('CS - Risk (HeadOf)', 'GRFCY1', 4),
    ('CS - Risk (HeadOf)', 'GRFRE1', 5),
    ('CS - Risk (HeadOf)', 'GRGDP1', 6),
    ('CS - Risk (HeadOf)', 'GRLCI1', 7),
    ('CS - Risk (HeadOf)', 'GRLUC1', 8),
    ('CS - Risk (HeadOf)', 'GRLUC2', 9),
    ('CS - Risk (HeadOf)', 'GRM36A', 10),
    ('CS - Risk (HeadOf)', 'GROFA3', 11),
    ('CS - Risk (HeadOf)', 'GROFA4', 12),
    ('CS - Risk (HeadOf)', 'GRTASA', 13),
    ('CS - Risk (Assistant)', 'GRCIN1', 1),
    ('CS - Risk (Assistant)', 'GRCOQ1', 2),
    ('CS - Risk (Assistant)', 'GRETH1', 3),
    ('CS - Risk (Assistant)', 'GRFCY1', 4),
    ('CS - Risk (Assistant)', 'GRFRE1', 5),
    ('CS - Risk (Assistant)', 'GRGDP1', 6),
    ('CS - Risk (Assistant)', 'GRLCI1', 7),
    ('CS - Risk (Assistant)', 'GRLUC1', 8),
    ('CS - Risk (Assistant)', 'GRM36A', 9),
    ('CS - Risk (Assistant)', 'GROFA3', 10),
    ('CS - Risk (Assistant)', 'GROFA4', 11),
    ('CS - Risk (Assistant)', 'GRTASA', 12),
    ('KLx-ext (W/o CACIB)', 'GRFCY1', 1),
    ('KLx-ext (W/o CACIB)', 'GRFRE1', 2),
    ('KLx-ext (W/o CACIB)', 'GRGDP1', 3),
    ('KLx-ext (W/o CACIB)', 'GRM36A', 4),
    ('KLx-ext (W/o CACIB)', 'GROFA4', 5),
    ('KLx-ext (W/o CACIB)', 'GRTASA', 6),
    ('KLx-ext CACIB', 'GRGDP1', 1),
    ('KLx-ext CACIB', 'GRM36A', 2),
    ('KLx-ext CACIB', 'GRTASA', 3)
    ) AS x(group_name, code, sort_order)
    JOIN pifor_target_groups g ON g.name = x.group_name
    JOIN pifor_codes c ON c.code = x.code;

    INSERT INTO pifor_applicability_rules (
        id, priority, category, business_unit_id, role_regex, target_group_id,
        created_at, created_by, updated_at, updated_by
    )
    SELECT gen_random_uuid(), x.priority, x.category, bu.id, x.role_regex, g.id, ts, 'system', ts, 'system'
    FROM (VALUES
        (10, 'KLx_Int', 'Corporate Services', 'head of|codir', 'CS - Risk (HeadOf)'),
        (20, 'KLx_Int', 'Corporate Services', 'risk.*assistant', 'CS - Risk (Assistant)'),
        (25, 'KLx_Int', 'CACIB', 'prm', 'PRM CACIB'),
        (30, 'KLx_Int', NULL::varchar, 'head of|prm|sourcing|facilities|procurement', 'HeadOf+PRM+Sourcing+Facilities+Procurement'),
        (40, 'KLx_Int', 'Corporate Services', '.*', 'CS-All'),
        (50, 'KLx_Int', 'CACIB', '.*', 'Operational CACIB'),
        (60, 'KLx_Int', NULL::varchar, '.*', 'Operational (w/o CACIB)'),
        (70, 'KLx_Ext', 'CACIB', '.*', 'KLx-ext CACIB'),
        (80, 'KLx_Ext', NULL::varchar, '.*', 'KLx-ext (W/o CACIB)')
    ) AS x(priority, category, bu_name, role_regex, group_name)
    LEFT JOIN business_units bu ON bu.canonical_name = x.bu_name
    JOIN pifor_target_groups g ON g.name = x.group_name;

    INSERT INTO pifor_course_mappings (
        id, pifor_code_id, course_code, provider_content_id, initial_deadline_days, provenance,
        created_at, created_by, updated_at, updated_by
    )
    SELECT gen_random_uuid(), c.id, x.course_code, x.provider_content_id, 30,
           'Synthetic PoC mapping; corporate semantic equivalence not asserted',
           ts, 'system', ts, 'system'
    FROM (VALUES
    ('GRCIN1', 'C00001', 'FOR-5738'),
    ('GRCOQ1', 'C00002', 'FOR-3194'),
    ('GRETH1', 'C00003', 'FOR-9061'),
    ('GRFCY1', 'C00004', 'FOR-3159'),
    ('GRFRE1', 'C00005', 'FOR-3154'),
    ('GRGDP1', 'C00006', 'FOR-8020'),
    ('GRLCI1', 'C00007', 'FOR-5574'),
    ('GRLUC1', 'C00008', 'FOR-3700'),
    ('GRLUC2', 'C00009', 'FOR-3163'),
    ('GRM36A', 'C00010', 'FOR-3161'),
    ('GROFA3', 'C00011', 'FOR-3165'),
    ('GROFA4', 'C00012', 'FOR-3233'),
    ('GRTASA', 'C00013', 'FOR-5587')
    ) AS x(code, course_code, provider_content_id)
    JOIN pifor_codes c ON c.code = x.code;
END $$;
