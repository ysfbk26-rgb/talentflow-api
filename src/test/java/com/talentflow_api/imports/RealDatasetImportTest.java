package com.talentflow_api.imports;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.service.ImportBatchSummary;
import com.talentflow_api.imports.service.ImportOrchestrationService;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * End-to-end import of the real hackathon datasets against PostgreSQL. Opt-in: set TALENTFLOW_DATASETS_DIR to the
 * Participants/src folder (containing 01_Reference_Datasets and 02_Complementary_Datasets).
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "TALENTFLOW_DATASETS_DIR", matches = ".+")
@TestMethodOrder(MethodOrderer.MethodName.class)
class RealDatasetImportTest {

    @Autowired
    private ImportOrchestrationService imports;

    @Autowired
    private JdbcTemplate jdbc;

    private ImportBatchSummary run(ImportSourceType type, String relative) throws Exception {
        Path file = Path.of(System.getenv("TALENTFLOW_DATASETS_DIR")).resolve(relative);
        return imports.importFile(
                type, file.getFileName().toString(), Files.readAllBytes(file), null, "it@example.invalid");
    }

    @Test
    void importsEverySupportedFileTwiceWithoutDuplicates() throws Exception {
        String ref = "01_Reference_Datasets/";
        String comp = "02_Complementary_Datasets/";
        Object[][] files = {
            {ImportSourceType.HR_REGISTER, ref + "KLx360_Employee_ 18 Nov 2026 15_15.xlsx"},
            {ImportSourceType.CONTRACT_HISTORY, comp + "Employee_Contract_History.csv"},
            {ImportSourceType.CATALOGUE, comp + "Training_Catalogue.csv"},
            {ImportSourceType.LEARNING_PATHS, comp + "Learning_Paths.csv"},
            {ImportSourceType.LEARNING_PATH_ASSIGNMENTS, comp + "Learning_Path_Assignments.csv"},
            {ImportSourceType.PLATFORM_ACCESS, comp + "Platform_Access.csv"},
            {ImportSourceType.IFCAM_ACTIVITY, ref + "20261118_Extract_IFCAM - Copia.csv"},
            {ImportSourceType.LINKEDIN, ref + "LinkedIn_LearnerDetail_30Sep2026-31Oct2026.csv"},
            {ImportSourceType.PLURALSIGHT, ref + "Pluralsight_CourseSummary_202610.csv"},
            {ImportSourceType.SUPPLEMENTARY_ACTIVITY, comp + "Supplementary_Learning_Activity.csv"},
        };
        for (Object[] file : files) {
            ImportBatchSummary first = run((ImportSourceType) file[0], (String) file[1]);
            System.out.println("FIRST  " + first);
        }
        long employees = count("employees");
        long activities = count("learning_activities");
        long courses = count("courses");
        for (Object[] file : files) {
            ImportBatchSummary second = run((ImportSourceType) file[0], (String) file[1]);
            System.out.println("SECOND " + second);
            assertThat(second.importedCount()).as("re-import of %s", file[1]).isZero();
        }
        long movementJoiners = jdbc.queryForObject(
                "select count(*) from employee_movements where scenario = 'NEW_JOINER' and processed_at is not null",
                Long.class);
        assertThat(count("employees")).isEqualTo(employees).isEqualTo(2360 + movementJoiners);
        assertThat(count("courses")).isEqualTo(courses).isEqualTo(385);
        assertThat(count("learning_activities")).isEqualTo(activities).isEqualTo(3870 + 603 + 67 + 190);
        assertThat(jdbc.queryForObject(
                        "select count(*) from learning_activities where employee_id is null and unresolved_email is not null",
                        Long.class))
                .as("IFCAM orphan rows kept unresolved")
                .isEqualTo(33);
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }
}
