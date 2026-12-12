package com.talentflow_api.imports.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.parsing.SourceRecord;
import com.talentflow_api.organization.domain.EmployeeType;
import com.talentflow_api.organization.domain.Gender;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HrEmployeeRecordTest {

    private static Map<String, String> tiago() {
        Map<String, String> values = new HashMap<>();
        values.put("Full Name", "Tiago Almeida");
        values.put("Employee Type", "Internal");
        values.put("Internal KLx", "K000002");
        values.put("Business Unit", "LCL");
        values.put("Email K Lx", " Tiago.Almeida.00002@Example.invalid ");
        values.put("Entry Date", "2022-11-13T12:00:00");
        values.put("Manager Email", "ADRIANA.RAMOS.01875@example.invalid");
        values.put("Gender", "Female");
        values.put("Is Active", "true");
        values.put("Is Invited", "false");
        return values;
    }

    @Test
    void mapsLiteralKlx360HeadersAndNormalizesEmails() {
        HrEmployeeRecord hr = HrEmployeeRecord.from(new SourceRecord(3, tiago()));

        assertThat(hr.employeeType()).isEqualTo(EmployeeType.INTERNAL);
        assertThat(hr.gender()).isEqualTo(Gender.FEMALE);
        assertThat(hr.personReference()).isEqualTo("tiago.almeida.00002@example.invalid");
        assertThat(hr.managerEmail()).isEqualTo("adriana.ramos.01875@example.invalid");
        assertThat(hr.entryDate()).hasToString("2022-11-13");
        assertThat(hr.active()).isTrue();
        assertThat(HrEmployeeRecord.HEADERS).hasSize(34);
    }

    @Test
    void rejectsUnknownEmployeeType() {
        Map<String, String> values = tiago();
        values.put("Employee Type", "Contractor");
        assertThatThrownBy(() -> HrEmployeeRecord.from(new SourceRecord(3, values)))
                .isInstanceOf(InvalidRowException.class);
    }
}
