package com.talentflow_api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class FoundationSchemaTest {

    private static final List<String> TABLES = List.of(
            "ai_interactions",
            "ai_recommendations",
            "app_users",
            "approval_stages",
            "approver_identities",
            "audit_events",
            "bu_aliases",
            "business_parameters",
            "business_units",
            "certifications",
            "courses",
            "domain_event_outbox",
            "employee_compliance_statuses",
            "employee_contract_histories",
            "employee_email_aliases",
            "employee_movements",
            "employee_secondary_business_units",
            "employee_skills",
            "employees",
            "ifcam_change_lines",
            "ifcam_directory_entries",
            "ifcam_directory_snapshots",
            "ifcam_processing_exceptions",
            "ifcam_sync_runs",
            "import_batches",
            "import_rows",
            "learning_activities",
            "learning_path_assignments",
            "learning_path_modules",
            "learning_paths",
            "learning_providers",
            "notifications",
            "obligations",
            "pifor_applicability_rules",
            "pifor_codes",
            "pifor_course_mappings",
            "pifor_target_group_codes",
            "pifor_target_groups",
            "platform_accesses",
            "roles",
            "skill_categories",
            "skills",
            "token_revocations",
            "training_approvals",
            "training_assignments",
            "training_requests",
            "user_roles");

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void flywaySchemaMatchesHibernateAndReferenceData() {
        Integer tableCount = jdbc.queryForObject("""
                SELECT count(*)
                FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE' AND table_name <> 'flyway_schema_history'
                """, Integer.class);
        assertThat(tableCount).isEqualTo(TABLES.size());

        List<String> present = jdbc.queryForList("""
                SELECT table_name
                FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
                """, String.class);
        assertThat(present).containsAll(TABLES);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM roles", Integer.class))
                .isEqualTo(4);
        assertThat(jdbc.queryForList("SELECT code FROM roles ORDER BY code", String.class))
                .containsExactly("EMPLOYEE", "FINANCE", "MANAGER", "TRAINING");

        assertThat(jdbc.queryForObject(
                        "SELECT param_value FROM business_parameters WHERE param_key = 'reference.date'", String.class))
                .isEqualTo("2026-12-10");
        assertThat(jdbc.queryForObject(
                        "SELECT param_value FROM business_parameters WHERE param_key = 'warning.training.short-days'",
                        String.class))
                .isEqualTo("15");
        assertThat(jdbc.queryForObject(
                        "SELECT param_value FROM business_parameters WHERE param_key = 'course.short-max-hours'",
                        String.class))
                .isEqualTo("20");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM business_units", Integer.class))
                .isEqualTo(19);
        assertThat(jdbc.queryForObject(
                        "SELECT ifcam_structure_external_id FROM business_units WHERE canonical_name = 'Degroof- Petercam'",
                        String.class))
                .isEqualTo("KLx_DEGROOF");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bu_aliases", Integer.class))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM learning_providers", Integer.class))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM approval_stages", Integer.class))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject(
                        "SELECT paid_only FROM approval_stages WHERE role_code = 'FINANCE'", Boolean.class))
                .isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pifor_codes", Integer.class))
                .isEqualTo(13);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pifor_target_groups", Integer.class))
                .isEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pifor_applicability_rules", Integer.class))
                .isEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pifor_course_mappings", Integer.class))
                .isEqualTo(13);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM pg_indexes WHERE indexname = 'idx_employees_email_klx_ci'",
                        Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM pg_indexes WHERE indexname = 'uk_obligations_employee_course'",
                        Integer.class))
                .isEqualTo(1);
    }
}
