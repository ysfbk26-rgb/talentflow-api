-- Baseline schema generated from the JPA model (Hibernate 7.4 / PostgreSQL 16).
-- Column types, nullability, enum checks, unique keys and foreign keys match
-- spring.jpa.hibernate.ddl-auto=validate. Additional indexes and business checks
-- are in V2. Reference data is in V3.

CREATE TABLE public.ai_interactions (
    missing_data_noted boolean NOT NULL,
    reference_date date,
    refused boolean NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    role_code character varying(40) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    refusal_reason character varying(500),
    scope_descriptor character varying(500),
    answer character varying(4000),
    question character varying(4000) NOT NULL,
    CONSTRAINT ai_interactions_role_code_check CHECK (((role_code)::text = ANY ((ARRAY['EMPLOYEE'::character varying, 'MANAGER'::character varying, 'TRAINING'::character varying, 'FINANCE'::character varying])::text[])))
);

CREATE TABLE public.ai_recommendations (
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    interaction_id uuid,
    audience_role character varying(40) NOT NULL,
    scope_type character varying(40) NOT NULL,
    scope_key character varying(128),
    created_by character varying(320),
    updated_by character varying(320),
    recommendation_text character varying(4000) NOT NULL,
    evidence_refs jsonb NOT NULL,
    CONSTRAINT ai_recommendations_audience_role_check CHECK (((audience_role)::text = ANY ((ARRAY['EMPLOYEE'::character varying, 'MANAGER'::character varying, 'TRAINING'::character varying, 'FINANCE'::character varying])::text[]))),
    CONSTRAINT ai_recommendations_scope_type_check CHECK (((scope_type)::text = ANY ((ARRAY['EMPLOYEE'::character varying, 'TEAM'::character varying, 'BUSINESS_UNIT'::character varying, 'COMPANY'::character varying])::text[])))
);

CREATE TABLE public.app_users (
    enabled boolean NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    employee_id uuid,
    id uuid NOT NULL,
    password_hash character varying(100) NOT NULL,
    created_by character varying(320),
    email character varying(320) NOT NULL,
    updated_by character varying(320)
);

CREATE TABLE public.approval_stages (
    paid_only boolean NOT NULL,
    sequence_no integer NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    role_code character varying(40) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    CONSTRAINT approval_stages_role_code_check CHECK (((role_code)::text = ANY ((ARRAY['EMPLOYEE'::character varying, 'MANAGER'::character varying, 'TRAINING'::character varying, 'FINANCE'::character varying])::text[])))
);

CREATE TABLE public.approver_identities (
    active boolean NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    role_code character varying(40) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    CONSTRAINT approver_identities_role_code_check CHECK (((role_code)::text = ANY ((ARRAY['EMPLOYEE'::character varying, 'MANAGER'::character varying, 'TRAINING'::character varying, 'FINANCE'::character varying])::text[])))
);

CREATE TABLE public.audit_events (
    source_row integer,
    created_at timestamp(6) with time zone NOT NULL,
    occurred_at timestamp(6) with time zone NOT NULL,
    actor_user_id uuid,
    id uuid NOT NULL,
    actor_role character varying(40),
    correlation_id character varying(64),
    entity_id character varying(64),
    entity_type character varying(64) NOT NULL,
    event_type character varying(64) NOT NULL,
    source_file character varying(512),
    message character varying(4000),
    after_state jsonb,
    before_state jsonb
);

CREATE TABLE public.bu_aliases (
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    business_unit_id uuid NOT NULL,
    id uuid NOT NULL,
    source_name character varying(128) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320)
);

CREATE TABLE public.business_parameters (
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    value_type character varying(16) NOT NULL,
    param_key character varying(128) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    description character varying(500) NOT NULL,
    param_value character varying(4000) NOT NULL,
    CONSTRAINT business_parameters_value_type_check CHECK (((value_type)::text = ANY ((ARRAY['DATE'::character varying, 'INTEGER'::character varying, 'DECIMAL'::character varying, 'TEXT'::character varying, 'BOOLEAN'::character varying])::text[])))
);

CREATE TABLE public.business_units (
    supported boolean NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    ifcam_structure_external_id character varying(64) NOT NULL,
    canonical_name character varying(128) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320)
);

CREATE TABLE public.certifications (
    cost_eur numeric(12,2) NOT NULL,
    currency character varying(3) NOT NULL,
    expiry_date date NOT NULL,
    obtained_date date NOT NULL,
    role_relevant boolean NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    validated_at timestamp(6) with time zone,
    employee_id uuid NOT NULL,
    id uuid NOT NULL,
    replaces_certification_id uuid,
    validated_by_user_id uuid,
    certification_code character varying(32) NOT NULL,
    validation_state character varying(40) NOT NULL,
    issuer character varying(250) NOT NULL,
    name character varying(250) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    evidence_reference character varying(500) NOT NULL,
    provenance character varying(500),
    CONSTRAINT certifications_validation_state_check CHECK (((validation_state)::text = ANY ((ARRAY['PENDING'::character varying, 'VALIDATED'::character varying, 'REJECTED'::character varying])::text[])))
);

CREATE TABLE public.courses (
    active boolean NOT NULL,
    cost_eur numeric(12,2) NOT NULL,
    duration_hours numeric(12,4),
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    provider_id uuid NOT NULL,
    course_code character varying(32) NOT NULL,
    category character varying(64) NOT NULL,
    provider_content_id character varying(128) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    title character varying(500) NOT NULL,
    url_provenance character varying(500),
    external_url character varying(2048),
    description character varying(4000)
);

CREATE TABLE public.domain_event_outbox (
    created_at timestamp(6) with time zone NOT NULL,
    occurred_at timestamp(6) with time zone NOT NULL,
    published_at timestamp(6) with time zone,
    id uuid NOT NULL,
    event_type character varying(128) NOT NULL,
    payload jsonb NOT NULL
);

CREATE TABLE public.employee_compliance_statuses (
    reference_date date NOT NULL,
    calculated_at timestamp(6) with time zone NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    employee_id uuid NOT NULL,
    id uuid NOT NULL,
    status character varying(40) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    eligibility_diagnostic character varying(500),
    CONSTRAINT employee_compliance_statuses_status_check CHECK (((status)::text = ANY ((ARRAY['COMPLIANT'::character varying, 'AT_RISK'::character varying, 'NON_COMPLIANT'::character varying, 'UNRESOLVED'::character varying, 'NOT_APPLICABLE'::character varying])::text[])))
);

CREATE TABLE public.employee_contract_histories (
    active boolean,
    date_of_birth date,
    entry_date date,
    internalization_date date,
    invited boolean,
    leave_date date,
    source_row integer NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    english_speaker character varying(8),
    french_speaker character varying(8),
    portuguese_speaker character varying(8),
    updated_at timestamp(6) with time zone NOT NULL,
    employee_id uuid,
    id uuid NOT NULL,
    external_klx_code character varying(32),
    internal_klx_code character varying(32),
    seniority character varying(32),
    employee_type character varying(40),
    gender character varying(40),
    nationality character varying(64),
    business_unit_name character varying(128),
    hr_role character varying(128),
    organization character varying(128),
    windows_account character varying(128),
    full_name character varying(250),
    job_title character varying(250),
    manager_name character varying(250),
    profile character varying(250),
    short_name character varying(250),
    team_name character varying(250),
    client_email character varying(320),
    created_by character varying(320),
    email character varying(320),
    email_klx character varying(320),
    manager_email character varying(320),
    person_reference character varying(320) NOT NULL,
    updated_by character varying(320),
    other_bu character varying(500),
    other_team character varying(500),
    commentary character varying(4000),
    hard_skills character varying(4000),
    soft_skills character varying(4000),
    CONSTRAINT employee_contract_histories_employee_type_check CHECK (((employee_type)::text = ANY ((ARRAY['INTERNAL'::character varying, 'EXTERNAL'::character varying])::text[]))),
    CONSTRAINT employee_contract_histories_gender_check CHECK (((gender)::text = ANY ((ARRAY['MALE'::character varying, 'FEMALE'::character varying])::text[])))
);

CREATE TABLE public.employee_email_aliases (
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    employee_id uuid NOT NULL,
    id uuid NOT NULL,
    source character varying(40) NOT NULL,
    created_by character varying(320),
    email character varying(320) NOT NULL,
    updated_by character varying(320),
    CONSTRAINT employee_email_aliases_source_check CHECK (((source)::text = ANY ((ARRAY['HR'::character varying, 'CONTRACT_HISTORY'::character varying, 'MOVEMENT'::character varying])::text[])))
);

CREATE TABLE public.employee_movements (
    effective_date date NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    processed_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone NOT NULL,
    employee_id uuid,
    id uuid NOT NULL,
    movement_code character varying(32) NOT NULL,
    scenario character varying(40) NOT NULL,
    employee_external_id_before character varying(64),
    provenance character varying(250),
    created_by character varying(320),
    employee_email_before character varying(320),
    updated_by character varying(320),
    after_state jsonb NOT NULL,
    before_state jsonb NOT NULL,
    CONSTRAINT employee_movements_scenario_check CHECK (((scenario)::text = ANY ((ARRAY['NEW_JOINER'::character varying, 'DEPARTURE'::character varying, 'INTERNALIZATION'::character varying, 'MANAGER_CHANGE'::character varying, 'BU_CHANGE'::character varying, 'EMPLOYEE_DATA_CHANGE'::character varying, 'INTERNAL_MOBILITY'::character varying, 'PIFOR_RECALCULATION'::character varying, 'UNCHANGED'::character varying])::text[])))
);

CREATE TABLE public.employee_secondary_business_units (
    source_order integer NOT NULL,
    business_unit_id uuid NOT NULL,
    employee_id uuid NOT NULL,
    id uuid NOT NULL
);

CREATE TABLE public.employees (
    active boolean NOT NULL,
    date_of_birth date,
    entry_date date,
    internalization_date date,
    invited boolean NOT NULL,
    leave_date date,
    created_at timestamp(6) with time zone NOT NULL,
    english_speaker character varying(8),
    french_speaker character varying(8),
    portuguese_speaker character varying(8),
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    manager_id uuid,
    primary_business_unit_id uuid,
    external_klx_code character varying(32),
    internal_klx_code character varying(32),
    seniority character varying(32),
    employee_type character varying(40) NOT NULL,
    gender character varying(40),
    nationality character varying(64),
    hr_role character varying(128),
    organization character varying(128),
    windows_account character varying(128),
    full_name character varying(250) NOT NULL,
    job_title character varying(250),
    profile character varying(250),
    short_name character varying(250),
    team_name character varying(250),
    client_email character varying(320),
    created_by character varying(320),
    email character varying(320),
    email_klx character varying(320),
    manager_email character varying(320),
    person_reference character varying(320) NOT NULL,
    updated_by character varying(320),
    other_team character varying(500),
    provenance character varying(500),
    commentary character varying(4000),
    hard_skills character varying(4000),
    soft_skills character varying(4000),
    CONSTRAINT employees_employee_type_check CHECK (((employee_type)::text = ANY ((ARRAY['INTERNAL'::character varying, 'EXTERNAL'::character varying])::text[]))),
    CONSTRAINT employees_gender_check CHECK (((gender)::text = ANY ((ARRAY['MALE'::character varying, 'FEMALE'::character varying])::text[])))
);

CREATE TABLE public.ifcam_change_lines (
    sort_order integer NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    sync_run_id uuid NOT NULL,
    action character varying(40) NOT NULL,
    field_name character varying(64) NOT NULL,
    external_id character varying(250) NOT NULL,
    after_value character varying(4000),
    before_value character varying(4000),
    CONSTRAINT ifcam_change_lines_action_check CHECK (((action)::text = ANY ((ARRAY['ADDED'::character varying, 'REMOVED'::character varying, 'MODIFIED'::character varying])::text[])))
);

CREATE TABLE public.ifcam_directory_entries (
    born_on date,
    domain_started_on date,
    finished_on date,
    insertion_order integer NOT NULL,
    job_started_on date,
    started_on date,
    created_at timestamp(6) with time zone NOT NULL,
    gender character varying(8),
    language_code character varying(8),
    prefix character varying(8),
    updated_at timestamp(6) with time zone NOT NULL,
    category character varying(16),
    employee_id uuid,
    id uuid NOT NULL,
    optional_enum_field_4 character varying(16),
    snapshot_id uuid NOT NULL,
    import_code_profils character varying(50),
    code character varying(250),
    external_id character varying(250) NOT NULL,
    first_name character varying(250) NOT NULL,
    import_domain_external_id character varying(250),
    import_name character varying(250),
    last_name character varying(250) NOT NULL,
    login character varying(250) NOT NULL,
    mail character varying(250) NOT NULL,
    manager_external_id character varying(250),
    password_clear character varying(250),
    position_title character varying(250),
    structure_external_id character varying(250),
    created_by character varying(320),
    updated_by character varying(320),
    optional_field_1 character varying(3500),
    optional_field_2 character varying(3500),
    optional_field_3 character varying(3500),
    optional_field_4 character varying(3500),
    optional_field_5 character varying(3500),
    CONSTRAINT ifcam_directory_entries_category_check CHECK (((category)::text = ANY ((ARRAY['KLx_Ext'::character varying, 'KLx_Int'::character varying])::text[])))
);

CREATE TABLE public.ifcam_directory_snapshots (
    reference_date date,
    created_at timestamp(6) with time zone NOT NULL,
    generated_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    kind character varying(40) NOT NULL,
    label character varying(128) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    source_file character varying(512),
    CONSTRAINT ifcam_directory_snapshots_kind_check CHECK (((kind)::text = ANY ((ARRAY['PREVIOUS_BASELINE'::character varying, 'GENERATED'::character varying])::text[])))
);

CREATE TABLE public.ifcam_processing_exceptions (
    created_at timestamp(6) with time zone NOT NULL,
    employee_id uuid,
    id uuid NOT NULL,
    sync_run_id uuid NOT NULL,
    exception_code character varying(64) NOT NULL,
    external_id character varying(250),
    message character varying(4000) NOT NULL
);

CREATE TABLE public.ifcam_sync_runs (
    reference_date date NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    finished_at timestamp(6) with time zone,
    started_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    actor_user_id uuid,
    baseline_snapshot_id uuid NOT NULL,
    id uuid NOT NULL,
    output_snapshot_id uuid,
    status character varying(40) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    CONSTRAINT ifcam_sync_runs_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'RUNNING'::character varying, 'COMPLETED'::character varying, 'FAILED'::character varying])::text[])))
);

CREATE TABLE public.import_batches (
    diagnostic_count integer NOT NULL,
    imported_count integer NOT NULL,
    row_count integer NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    finished_at timestamp(6) with time zone,
    started_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    source_type character varying(40) NOT NULL,
    status character varying(40) NOT NULL,
    content_sha256 character varying(64) NOT NULL,
    period_label character varying(128),
    created_by character varying(320),
    imported_by character varying(320),
    updated_by character varying(320),
    file_name character varying(512) NOT NULL,
    CONSTRAINT import_batches_source_type_check CHECK (((source_type)::text = ANY ((ARRAY['IFCAM_ACTIVITY'::character varying, 'LINKEDIN'::character varying, 'PLURALSIGHT'::character varying, 'HR_REGISTER'::character varying, 'CONTRACT_HISTORY'::character varying, 'MOVEMENTS'::character varying, 'CATALOGUE'::character varying, 'ASSIGNMENTS'::character varying, 'REQUESTS'::character varying, 'APPROVALS'::character varying, 'CERTIFICATIONS'::character varying, 'PLATFORM_ACCESS'::character varying, 'LEARNING_PATHS'::character varying, 'LEARNING_PATH_ASSIGNMENTS'::character varying, 'SUPPLEMENTARY_ACTIVITY'::character varying, 'PIFOR_MAPPING'::character varying, 'PREVIOUS_DIRECTORY'::character varying])::text[]))),
    CONSTRAINT import_batches_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'COMPLETED'::character varying, 'COMPLETED_WITH_DIAGNOSTICS'::character varying, 'FAILED'::character varying])::text[])))
);

CREATE TABLE public.import_rows (
    source_row_number integer NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    batch_id uuid NOT NULL,
    id uuid NOT NULL,
    learning_activity_id uuid,
    disposition character varying(40) NOT NULL,
    diagnostic_code character varying(64),
    diagnostic_message character varying(4000),
    raw_payload jsonb NOT NULL,
    CONSTRAINT import_rows_disposition_check CHECK (((disposition)::text = ANY ((ARRAY['IMPORTED'::character varying, 'DUPLICATE'::character varying, 'UNMATCHED'::character varying, 'AMBIGUOUS'::character varying, 'REJECTED'::character varying])::text[])))
);

CREATE TABLE public.learning_activities (
    activity_date date,
    completed boolean NOT NULL,
    estimated_duration_hours numeric(14,4),
    progress_percent numeric(7,4),
    registration_end date,
    registration_start date,
    spent_hours numeric(14,4),
    completion_at timestamp(6) with time zone,
    created_at timestamp(6) with time zone NOT NULL,
    first_completion_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone NOT NULL,
    course_id uuid,
    employee_id uuid,
    id uuid NOT NULL,
    import_batch_id uuid,
    provider_id uuid NOT NULL,
    request_id uuid,
    success_flag character varying(16),
    raw_progress_value character varying(32),
    activity_origin character varying(40) NOT NULL,
    content_type character varying(64),
    grouping_code character varying(64),
    external_subject_id character varying(128),
    provider_content_id character varying(128),
    created_by character varying(320),
    unresolved_email character varying(320),
    updated_by character varying(320),
    content_name character varying(500),
    provenance character varying(500),
    session_name character varying(500),
    source_natural_key character varying(512) NOT NULL,
    CONSTRAINT learning_activities_activity_origin_check CHECK (((activity_origin)::text = ANY ((ARRAY['PROVIDER_EXTRACT'::character varying, 'SUPPLEMENTARY'::character varying])::text[])))
);

CREATE TABLE public.learning_path_assignments (
    assigned_date date NOT NULL,
    target_date date,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    employee_id uuid NOT NULL,
    id uuid NOT NULL,
    learning_path_id uuid NOT NULL,
    assignment_code character varying(32) NOT NULL,
    provenance character varying(250),
    created_by character varying(320),
    updated_by character varying(320)
);

CREATE TABLE public.learning_path_modules (
    mandatory boolean NOT NULL,
    sequence_no integer NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    course_id uuid NOT NULL,
    id uuid NOT NULL,
    learning_path_id uuid NOT NULL,
    module_code character varying(32) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320)
);

CREATE TABLE public.learning_paths (
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    path_code character varying(32) NOT NULL,
    name character varying(250) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320)
);

CREATE TABLE public.learning_providers (
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    code character varying(40) NOT NULL,
    name character varying(128) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    CONSTRAINT learning_providers_code_check CHECK (((code)::text = ANY ((ARRAY['IFCAM'::character varying, 'LINKEDIN'::character varying, 'PLURALSIGHT'::character varying])::text[])))
);

CREATE TABLE public.notifications (
    created_at timestamp(6) with time zone NOT NULL,
    read_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    recipient_employee_id uuid NOT NULL,
    notification_type character varying(40) NOT NULL,
    recipient_role character varying(40),
    related_entity_id character varying(64),
    related_entity_type character varying(64),
    event_key character varying(200) NOT NULL,
    title character varying(250) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    body character varying(4000),
    CONSTRAINT notifications_notification_type_check CHECK (((notification_type)::text = ANY ((ARRAY['AT_RISK'::character varying, 'NON_COMPLIANT'::character varying, 'APPROVAL_PENDING'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'RECOMMENDATION'::character varying, 'MANDATORY_ASSIGNMENT'::character varying, 'REMINDER'::character varying])::text[]))),
    CONSTRAINT notifications_recipient_role_check CHECK (((recipient_role)::text = ANY ((ARRAY['EMPLOYEE'::character varying, 'MANAGER'::character varying, 'TRAINING'::character varying, 'FINANCE'::character varying])::text[])))
);

CREATE TABLE public.obligations (
    completed_late boolean,
    reference_date date,
    target_date date,
    calculated_at timestamp(6) with time zone,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    certification_id uuid,
    course_id uuid,
    employee_id uuid NOT NULL,
    id uuid NOT NULL,
    pifor_code character varying(32),
    compliance_status character varying(40),
    kind character varying(40) NOT NULL,
    training_status character varying(40),
    created_by character varying(320),
    updated_by character varying(320),
    CONSTRAINT obligations_compliance_status_check CHECK (((compliance_status)::text = ANY ((ARRAY['COMPLIANT'::character varying, 'AT_RISK'::character varying, 'NON_COMPLIANT'::character varying])::text[]))),
    CONSTRAINT obligations_kind_check CHECK (((kind)::text = ANY ((ARRAY['TRAINING'::character varying, 'CERTIFICATION'::character varying])::text[]))),
    CONSTRAINT obligations_training_status_check CHECK (((training_status)::text = ANY ((ARRAY['COMPLETED'::character varying, 'NOT_COMPLETED'::character varying, 'IN_PROGRESS'::character varying, 'NOT_STARTED'::character varying])::text[])))
);

CREATE TABLE public.pifor_applicability_rules (
    priority integer NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    business_unit_id uuid,
    category character varying(16) NOT NULL,
    id uuid NOT NULL,
    target_group_id uuid NOT NULL,
    role_regex character varying(250) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    CONSTRAINT pifor_applicability_rules_category_check CHECK (((category)::text = ANY ((ARRAY['KLx_Ext'::character varying, 'KLx_Int'::character varying])::text[])))
);

CREATE TABLE public.pifor_codes (
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    code character varying(32) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320)
);

CREATE TABLE public.pifor_course_mappings (
    initial_deadline_days integer NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    course_id uuid,
    id uuid NOT NULL,
    pifor_code_id uuid NOT NULL,
    course_code character varying(32) NOT NULL,
    provider_content_id character varying(128) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    provenance character varying(500)
);

CREATE TABLE public.pifor_target_group_codes (
    sort_order integer NOT NULL,
    id uuid NOT NULL,
    pifor_code_id uuid NOT NULL,
    target_group_id uuid NOT NULL
);

CREATE TABLE public.pifor_target_groups (
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    category character varying(16) NOT NULL,
    id uuid NOT NULL,
    name character varying(128) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    CONSTRAINT pifor_target_groups_category_check CHECK (((category)::text = ANY ((ARRAY['KLx_Ext'::character varying, 'KLx_Int'::character varying])::text[])))
);

CREATE TABLE public.platform_accesses (
    renewal_date date,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    employee_id uuid NOT NULL,
    id uuid NOT NULL,
    provider_id uuid NOT NULL,
    access_code character varying(32) NOT NULL,
    state character varying(40) NOT NULL,
    provenance character varying(250),
    created_by character varying(320),
    updated_by character varying(320),
    CONSTRAINT platform_accesses_state_check CHECK (((state)::text = ANY ((ARRAY['ACTIVE'::character varying, 'INACTIVE'::character varying, 'UNKNOWN'::character varying])::text[])))
);

CREATE TABLE public.roles (
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    code character varying(40) NOT NULL,
    created_by character varying(320),
    updated_by character varying(320),
    description character varying(255) NOT NULL,
    CONSTRAINT roles_code_check CHECK (((code)::text = ANY ((ARRAY['EMPLOYEE'::character varying, 'MANAGER'::character varying, 'TRAINING'::character varying, 'FINANCE'::character varying])::text[])))
);

CREATE TABLE public.token_revocations (
    expires_at timestamp(6) with time zone NOT NULL,
    revoked_at timestamp(6) with time zone NOT NULL,
    user_id uuid NOT NULL,
    jti character varying(64) NOT NULL
);

CREATE TABLE public.training_approvals (
    decision_date date NOT NULL,
    sequence_no integer NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    approver_user_id uuid,
    id uuid NOT NULL,
    request_id uuid NOT NULL,
    approval_code character varying(32) NOT NULL,
    decision character varying(40) NOT NULL,
    role_code character varying(40) NOT NULL,
    provenance character varying(250),
    created_by character varying(320),
    updated_by character varying(320),
    CONSTRAINT training_approvals_decision_check CHECK (((decision)::text = ANY ((ARRAY['APPROVED'::character varying, 'REJECTED'::character varying])::text[]))),
    CONSTRAINT training_approvals_role_code_check CHECK (((role_code)::text = ANY ((ARRAY['EMPLOYEE'::character varying, 'MANAGER'::character varying, 'TRAINING'::character varying, 'FINANCE'::character varying])::text[])))
);

CREATE TABLE public.training_assignments (
    assigned_date date NOT NULL,
    target_date date,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    assigned_by_user_id uuid,
    course_id uuid NOT NULL,
    employee_id uuid NOT NULL,
    id uuid NOT NULL,
    assignment_code character varying(32) NOT NULL,
    assignment_type character varying(40) NOT NULL,
    recommendation_response character varying(40),
    provenance character varying(250),
    created_by character varying(320),
    updated_by character varying(320),
    CONSTRAINT training_assignments_assignment_type_check CHECK (((assignment_type)::text = ANY ((ARRAY['MANDATORY'::character varying, 'RECOMMENDATION'::character varying, 'VOLUNTARY'::character varying])::text[]))),
    CONSTRAINT training_assignments_recommendation_response_check CHECK (((recommendation_response)::text = ANY ((ARRAY['PENDING'::character varying, 'ACCEPTED'::character varying, 'DECLINED'::character varying])::text[])))
);

CREATE TABLE public.training_requests (
    cost_eur numeric(12,2) NOT NULL,
    currency character varying(3) NOT NULL,
    duration_hours numeric(12,4),
    request_date date NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    certification_id uuid,
    course_id uuid,
    employee_id uuid NOT NULL,
    id uuid NOT NULL,
    request_code character varying(32) NOT NULL,
    state character varying(40) NOT NULL,
    cost_centre character varying(64),
    provenance character varying(250),
    created_by character varying(320),
    updated_by character varying(320),
    justification character varying(4000) NOT NULL,
    CONSTRAINT training_requests_state_check CHECK (((state)::text = ANY ((ARRAY['PENDING'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying])::text[])))
);

CREATE TABLE public.user_roles (
    granted_at timestamp(6) with time zone NOT NULL,
    id uuid NOT NULL,
    role_id uuid NOT NULL,
    user_id uuid NOT NULL
);

ALTER TABLE ONLY public.ai_interactions
    ADD CONSTRAINT ai_interactions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.ai_recommendations
    ADD CONSTRAINT ai_recommendations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.app_users
    ADD CONSTRAINT app_users_email_key UNIQUE (email);

ALTER TABLE ONLY public.app_users
    ADD CONSTRAINT app_users_employee_id_key UNIQUE (employee_id);

ALTER TABLE ONLY public.app_users
    ADD CONSTRAINT app_users_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.approval_stages
    ADD CONSTRAINT approval_stages_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.approval_stages
    ADD CONSTRAINT approval_stages_role_code_key UNIQUE (role_code);

ALTER TABLE ONLY public.approval_stages
    ADD CONSTRAINT approval_stages_sequence_no_key UNIQUE (sequence_no);

ALTER TABLE ONLY public.approver_identities
    ADD CONSTRAINT approver_identities_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.audit_events
    ADD CONSTRAINT audit_events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.bu_aliases
    ADD CONSTRAINT bu_aliases_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.bu_aliases
    ADD CONSTRAINT bu_aliases_source_name_key UNIQUE (source_name);

ALTER TABLE ONLY public.business_parameters
    ADD CONSTRAINT business_parameters_param_key_key UNIQUE (param_key);

ALTER TABLE ONLY public.business_parameters
    ADD CONSTRAINT business_parameters_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.business_units
    ADD CONSTRAINT business_units_canonical_name_key UNIQUE (canonical_name);

ALTER TABLE ONLY public.business_units
    ADD CONSTRAINT business_units_ifcam_structure_external_id_key UNIQUE (ifcam_structure_external_id);

ALTER TABLE ONLY public.business_units
    ADD CONSTRAINT business_units_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.certifications
    ADD CONSTRAINT certifications_certification_code_key UNIQUE (certification_code);

ALTER TABLE ONLY public.certifications
    ADD CONSTRAINT certifications_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.courses
    ADD CONSTRAINT courses_course_code_key UNIQUE (course_code);

ALTER TABLE ONLY public.courses
    ADD CONSTRAINT courses_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.domain_event_outbox
    ADD CONSTRAINT domain_event_outbox_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.employee_compliance_statuses
    ADD CONSTRAINT employee_compliance_statuses_employee_id_key UNIQUE (employee_id);

ALTER TABLE ONLY public.employee_compliance_statuses
    ADD CONSTRAINT employee_compliance_statuses_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.employee_contract_histories
    ADD CONSTRAINT employee_contract_histories_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.employee_email_aliases
    ADD CONSTRAINT employee_email_aliases_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.employee_movements
    ADD CONSTRAINT employee_movements_movement_code_key UNIQUE (movement_code);

ALTER TABLE ONLY public.employee_movements
    ADD CONSTRAINT employee_movements_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.employee_secondary_business_units
    ADD CONSTRAINT employee_secondary_business_units_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.employees
    ADD CONSTRAINT employees_person_reference_key UNIQUE (person_reference);

ALTER TABLE ONLY public.employees
    ADD CONSTRAINT employees_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.ifcam_change_lines
    ADD CONSTRAINT ifcam_change_lines_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.ifcam_directory_entries
    ADD CONSTRAINT ifcam_directory_entries_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.ifcam_directory_snapshots
    ADD CONSTRAINT ifcam_directory_snapshots_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.ifcam_processing_exceptions
    ADD CONSTRAINT ifcam_processing_exceptions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.ifcam_sync_runs
    ADD CONSTRAINT ifcam_sync_runs_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.import_batches
    ADD CONSTRAINT import_batches_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.import_rows
    ADD CONSTRAINT import_rows_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.learning_activities
    ADD CONSTRAINT learning_activities_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.learning_path_assignments
    ADD CONSTRAINT learning_path_assignments_assignment_code_key UNIQUE (assignment_code);

ALTER TABLE ONLY public.learning_path_assignments
    ADD CONSTRAINT learning_path_assignments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.learning_path_modules
    ADD CONSTRAINT learning_path_modules_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.learning_paths
    ADD CONSTRAINT learning_paths_path_code_key UNIQUE (path_code);

ALTER TABLE ONLY public.learning_paths
    ADD CONSTRAINT learning_paths_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.learning_providers
    ADD CONSTRAINT learning_providers_code_key UNIQUE (code);

ALTER TABLE ONLY public.learning_providers
    ADD CONSTRAINT learning_providers_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT notifications_event_key_key UNIQUE (event_key);

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT notifications_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.obligations
    ADD CONSTRAINT obligations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.pifor_applicability_rules
    ADD CONSTRAINT pifor_applicability_rules_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.pifor_applicability_rules
    ADD CONSTRAINT pifor_applicability_rules_priority_key UNIQUE (priority);

ALTER TABLE ONLY public.pifor_codes
    ADD CONSTRAINT pifor_codes_code_key UNIQUE (code);

ALTER TABLE ONLY public.pifor_codes
    ADD CONSTRAINT pifor_codes_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.pifor_course_mappings
    ADD CONSTRAINT pifor_course_mappings_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.pifor_target_group_codes
    ADD CONSTRAINT pifor_target_group_codes_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.pifor_target_groups
    ADD CONSTRAINT pifor_target_groups_name_key UNIQUE (name);

ALTER TABLE ONLY public.pifor_target_groups
    ADD CONSTRAINT pifor_target_groups_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.platform_accesses
    ADD CONSTRAINT platform_accesses_access_code_key UNIQUE (access_code);

ALTER TABLE ONLY public.platform_accesses
    ADD CONSTRAINT platform_accesses_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT roles_code_key UNIQUE (code);

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT roles_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.token_revocations
    ADD CONSTRAINT token_revocations_pkey PRIMARY KEY (jti);

ALTER TABLE ONLY public.training_approvals
    ADD CONSTRAINT training_approvals_approval_code_key UNIQUE (approval_code);

ALTER TABLE ONLY public.training_approvals
    ADD CONSTRAINT training_approvals_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.training_assignments
    ADD CONSTRAINT training_assignments_assignment_code_key UNIQUE (assignment_code);

ALTER TABLE ONLY public.training_assignments
    ADD CONSTRAINT training_assignments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.training_requests
    ADD CONSTRAINT training_requests_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.training_requests
    ADD CONSTRAINT training_requests_request_code_key UNIQUE (request_code);

ALTER TABLE ONLY public.approver_identities
    ADD CONSTRAINT uk_approver_identities_role_user UNIQUE (role_code, user_id);

ALTER TABLE ONLY public.employee_contract_histories
    ADD CONSTRAINT uk_contract_history_person_row UNIQUE (person_reference, source_row);

ALTER TABLE ONLY public.courses
    ADD CONSTRAINT uk_courses_provider_content UNIQUE (provider_id, provider_content_id);

ALTER TABLE ONLY public.employee_secondary_business_units
    ADD CONSTRAINT uk_employee_secondary_bu UNIQUE (employee_id, business_unit_id);

ALTER TABLE ONLY public.ifcam_change_lines
    ADD CONSTRAINT uk_ifcam_change_lines_field UNIQUE (sync_run_id, external_id, field_name);

ALTER TABLE ONLY public.ifcam_directory_entries
    ADD CONSTRAINT uk_ifcam_entries_snapshot_external UNIQUE (snapshot_id, external_id);

ALTER TABLE ONLY public.ifcam_directory_entries
    ADD CONSTRAINT uk_ifcam_entries_snapshot_order UNIQUE (snapshot_id, insertion_order);

ALTER TABLE ONLY public.import_rows
    ADD CONSTRAINT uk_import_rows_batch_row UNIQUE (batch_id, source_row_number);

ALTER TABLE ONLY public.learning_activities
    ADD CONSTRAINT uk_learning_activities_natural_key UNIQUE (provider_id, activity_origin, source_natural_key);

ALTER TABLE ONLY public.learning_path_modules
    ADD CONSTRAINT uk_path_modules_code UNIQUE (learning_path_id, module_code);

ALTER TABLE ONLY public.learning_path_modules
    ADD CONSTRAINT uk_path_modules_sequence UNIQUE (learning_path_id, sequence_no);

ALTER TABLE ONLY public.pifor_course_mappings
    ADD CONSTRAINT uk_pifor_course_mappings_code_course UNIQUE (pifor_code_id, course_code);

ALTER TABLE ONLY public.pifor_target_group_codes
    ADD CONSTRAINT uk_pifor_group_code UNIQUE (target_group_id, pifor_code_id);

ALTER TABLE ONLY public.platform_accesses
    ADD CONSTRAINT uk_platform_accesses_employee_provider UNIQUE (employee_id, provider_id);

ALTER TABLE ONLY public.training_approvals
    ADD CONSTRAINT uk_training_approvals_request_sequence UNIQUE (request_id, sequence_no);

ALTER TABLE ONLY public.user_roles
    ADD CONSTRAINT uk_user_roles_user_role UNIQUE (user_id, role_id);

ALTER TABLE ONLY public.user_roles
    ADD CONSTRAINT user_roles_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.learning_activities
    ADD CONSTRAINT fk1wk7p3nlr1dba3jib2h03j2q3 FOREIGN KEY (import_batch_id) REFERENCES public.import_batches(id);

ALTER TABLE ONLY public.training_approvals
    ADD CONSTRAINT fk2m3qaos6qe1n5uoswksdgcn24 FOREIGN KEY (approver_user_id) REFERENCES public.app_users(id);

ALTER TABLE ONLY public.learning_path_assignments
    ADD CONSTRAINT fk3lvnqbto94vi41q8i7y5dxjhn FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.import_rows
    ADD CONSTRAINT fk3qq50mfoa0c2p9pkwm9dd3awf FOREIGN KEY (batch_id) REFERENCES public.import_batches(id);

ALTER TABLE ONLY public.learning_path_assignments
    ADD CONSTRAINT fk3remmj5ykygv4k2uwduj97ogk FOREIGN KEY (learning_path_id) REFERENCES public.learning_paths(id);

ALTER TABLE ONLY public.token_revocations
    ADD CONSTRAINT fk42tponxdcnq0qnhjjd8dc6gsx FOREIGN KEY (user_id) REFERENCES public.app_users(id);

ALTER TABLE ONLY public.training_requests
    ADD CONSTRAINT fk44xugggslr0j0ap0g4wh7w929 FOREIGN KEY (certification_id) REFERENCES public.certifications(id);

ALTER TABLE ONLY public.learning_activities
    ADD CONSTRAINT fk5b4hmph1vyi1nu2jc5jgqakxo FOREIGN KEY (course_id) REFERENCES public.courses(id);

ALTER TABLE ONLY public.training_requests
    ADD CONSTRAINT fk5nn9xxhd6oa65mef5n2gk09ak FOREIGN KEY (course_id) REFERENCES public.courses(id);

ALTER TABLE ONLY public.training_requests
    ADD CONSTRAINT fk5yjfycd5lsmeja51j33wwjoh9 FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.obligations
    ADD CONSTRAINT fk6rl8mm7p5cdfj8y693df5w4ge FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.training_assignments
    ADD CONSTRAINT fk6ugygyavcbv7i7usqs4qa9kh1 FOREIGN KEY (assigned_by_user_id) REFERENCES public.app_users(id);

ALTER TABLE ONLY public.platform_accesses
    ADD CONSTRAINT fk7dn3lv1j7xmrdpkfjx0wa2b8v FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.certifications
    ADD CONSTRAINT fk8jk3p8d9bytcopb1mb9yb3to9 FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT fka5xnmnomd3hrapls7xcmkin1m FOREIGN KEY (recipient_employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.learning_activities
    ADD CONSTRAINT fkadea85aomqb7fy43jpmkwyyyy FOREIGN KEY (request_id) REFERENCES public.training_requests(id);

ALTER TABLE ONLY public.user_roles
    ADD CONSTRAINT fkaf154i5th4vvgbahf8b8pa688 FOREIGN KEY (user_id) REFERENCES public.app_users(id);

ALTER TABLE ONLY public.pifor_course_mappings
    ADD CONSTRAINT fkayjmdkuithpdi2udb9840o5fw FOREIGN KEY (pifor_code_id) REFERENCES public.pifor_codes(id);

ALTER TABLE ONLY public.pifor_course_mappings
    ADD CONSTRAINT fkc6aa55igig2wkofq8ecl14q6q FOREIGN KEY (course_id) REFERENCES public.courses(id);

ALTER TABLE ONLY public.app_users
    ADD CONSTRAINT fkcmx8o0c2v175ulxlffad14kxo FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.training_assignments
    ADD CONSTRAINT fkdg62vcdnvtfd1dnnge4xmvipj FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.obligations
    ADD CONSTRAINT fkduxx4yx8w6uebpo4yedci5u1v FOREIGN KEY (course_id) REFERENCES public.courses(id);

ALTER TABLE ONLY public.learning_activities
    ADD CONSTRAINT fke8clhgm6692rx27tlqccpycm0 FOREIGN KEY (provider_id) REFERENCES public.learning_providers(id);

ALTER TABLE ONLY public.learning_path_modules
    ADD CONSTRAINT fkevaw74xxmvlll66h9aoqvikk0 FOREIGN KEY (course_id) REFERENCES public.courses(id);

ALTER TABLE ONLY public.ifcam_processing_exceptions
    ADD CONSTRAINT fkfawl6fhoe13w6pa64vdxvqvow FOREIGN KEY (sync_run_id) REFERENCES public.ifcam_sync_runs(id);

ALTER TABLE ONLY public.ifcam_change_lines
    ADD CONSTRAINT fkg39eeae5sp42a5tjg3m83001e FOREIGN KEY (sync_run_id) REFERENCES public.ifcam_sync_runs(id);

ALTER TABLE ONLY public.certifications
    ADD CONSTRAINT fkg9kevgs92k1kmdjidm9e403u9 FOREIGN KEY (validated_by_user_id) REFERENCES public.app_users(id);

ALTER TABLE ONLY public.ifcam_directory_entries
    ADD CONSTRAINT fkgb3ns3pqyw1bpjb6yi6w4i4kq FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.user_roles
    ADD CONSTRAINT fkh8ciramu9cc9q3qcqiv4ue8a6 FOREIGN KEY (role_id) REFERENCES public.roles(id);

ALTER TABLE ONLY public.training_approvals
    ADD CONSTRAINT fkhg3rbkdve81018w8u4ie8sdq1 FOREIGN KEY (request_id) REFERENCES public.training_requests(id);

ALTER TABLE ONLY public.import_rows
    ADD CONSTRAINT fkhgp3rdeh71r8vnkhu3tdhsahy FOREIGN KEY (learning_activity_id) REFERENCES public.learning_activities(id);

ALTER TABLE ONLY public.ifcam_processing_exceptions
    ADD CONSTRAINT fkhij23w6mkxd56ctwoai67crt3 FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.employees
    ADD CONSTRAINT fki4365uo9af35g7jtbc2rteukt FOREIGN KEY (manager_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.ifcam_directory_entries
    ADD CONSTRAINT fki80nqmsdhedeph9iurjbplg8e FOREIGN KEY (snapshot_id) REFERENCES public.ifcam_directory_snapshots(id);

ALTER TABLE ONLY public.employee_email_aliases
    ADD CONSTRAINT fki881p4xdl7l2ah5thca19ti43 FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.ifcam_sync_runs
    ADD CONSTRAINT fki937h7rbdolf58wa723c3x6w2 FOREIGN KEY (output_snapshot_id) REFERENCES public.ifcam_directory_snapshots(id);

ALTER TABLE ONLY public.learning_path_modules
    ADD CONSTRAINT fkifhdo1s9wecjhab4y4cevbit8 FOREIGN KEY (learning_path_id) REFERENCES public.learning_paths(id);

ALTER TABLE ONLY public.ai_recommendations
    ADD CONSTRAINT fkive9bhkx7kgm7cwy4ibifaooi FOREIGN KEY (interaction_id) REFERENCES public.ai_interactions(id);

ALTER TABLE ONLY public.employee_secondary_business_units
    ADD CONSTRAINT fkj6fpj92up4bi2p7krn55ibdfl FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.bu_aliases
    ADD CONSTRAINT fkjm7b36a40ocl4nowg2ow74d4l FOREIGN KEY (business_unit_id) REFERENCES public.business_units(id);

ALTER TABLE ONLY public.pifor_target_group_codes
    ADD CONSTRAINT fkjvad4ul64upbh9imkkalpmsae FOREIGN KEY (target_group_id) REFERENCES public.pifor_target_groups(id);

ALTER TABLE ONLY public.pifor_target_group_codes
    ADD CONSTRAINT fkk1mnnoan8pf9ra0tqw0c8lmp FOREIGN KEY (pifor_code_id) REFERENCES public.pifor_codes(id);

ALTER TABLE ONLY public.platform_accesses
    ADD CONSTRAINT fkksbvlbdhxuyod5igi3b92sdlw FOREIGN KEY (provider_id) REFERENCES public.learning_providers(id);

ALTER TABLE ONLY public.courses
    ADD CONSTRAINT fkld3rvna3r30ha72pn5goat3rb FOREIGN KEY (provider_id) REFERENCES public.learning_providers(id);

ALTER TABLE ONLY public.employee_contract_histories
    ADD CONSTRAINT fkljnknanppcktek65hx7uvgt8s FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.employee_compliance_statuses
    ADD CONSTRAINT fklykibnnwq687ltlvv72501ppe FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.employees
    ADD CONSTRAINT fklyxcfs2m3ma06op2qgdv0rvfu FOREIGN KEY (primary_business_unit_id) REFERENCES public.business_units(id);

ALTER TABLE ONLY public.employee_movements
    ADD CONSTRAINT fko5nqqn1gcsaumolqjbektmbve FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.audit_events
    ADD CONSTRAINT fkp6e1o6wyrjn3051i2g794vyjn FOREIGN KEY (actor_user_id) REFERENCES public.app_users(id);

ALTER TABLE ONLY public.ifcam_sync_runs
    ADD CONSTRAINT fkp7di4wy7uht6ud6bnnvhkjqw FOREIGN KEY (actor_user_id) REFERENCES public.app_users(id);

ALTER TABLE ONLY public.learning_activities
    ADD CONSTRAINT fkr181vvofkq2cgiifmr20v5tbf FOREIGN KEY (employee_id) REFERENCES public.employees(id);

ALTER TABLE ONLY public.pifor_applicability_rules
    ADD CONSTRAINT fkrd5vhsdjporx4nmqnam9ww5sc FOREIGN KEY (business_unit_id) REFERENCES public.business_units(id);

ALTER TABLE ONLY public.approver_identities
    ADD CONSTRAINT fkrlik0tadyqam0wee8yhid2hsy FOREIGN KEY (user_id) REFERENCES public.app_users(id);

ALTER TABLE ONLY public.training_assignments
    ADD CONSTRAINT fkrn7fi0pnmj73gdah61rwlswfn FOREIGN KEY (course_id) REFERENCES public.courses(id);

ALTER TABLE ONLY public.ifcam_sync_runs
    ADD CONSTRAINT fks2pyw42l2fe85hgy6ts0fdopp FOREIGN KEY (baseline_snapshot_id) REFERENCES public.ifcam_directory_snapshots(id);

ALTER TABLE ONLY public.pifor_applicability_rules
    ADD CONSTRAINT fks67jrs5chw3clyvnugjlet7fv FOREIGN KEY (target_group_id) REFERENCES public.pifor_target_groups(id);

ALTER TABLE ONLY public.employee_secondary_business_units
    ADD CONSTRAINT fksu73x67j19xpea8sw1557v8c6 FOREIGN KEY (business_unit_id) REFERENCES public.business_units(id);

ALTER TABLE ONLY public.ai_interactions
    ADD CONSTRAINT fkt0d5ptnxraeu46rtlm3ebqxmm FOREIGN KEY (user_id) REFERENCES public.app_users(id);

ALTER TABLE ONLY public.certifications
    ADD CONSTRAINT fktcufgjgyfdtkmux70gax0kbxe FOREIGN KEY (replaces_certification_id) REFERENCES public.certifications(id);

ALTER TABLE ONLY public.obligations
    ADD CONSTRAINT fktnt7gt6of89b4dtjdrsffhqxv FOREIGN KEY (certification_id) REFERENCES public.certifications(id);
