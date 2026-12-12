package com.talentflow_api.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentflow_api.imports.parsing.ImportFormatException;
import com.talentflow_api.imports.parsing.InvalidRowException;
import com.talentflow_api.imports.service.DiagnosticSeverity;
import com.talentflow_api.imports.service.ImportDiagnosticCode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class DomainExceptionTest {

    @Test
    void exposesCodeStatusAndNotFoundMessage() {
        DomainException exception = new DomainException("not-allowed", HttpStatus.FORBIDDEN, "nope");
        assertThat(exception.getCode()).isEqualTo("not-allowed");
        assertThat(exception.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exception).hasMessage("nope");

        ResourceNotFoundException missing = new ResourceNotFoundException("Employee", "e1");
        assertThat(missing.getCode()).isEqualTo("resource-not-found");
        assertThat(missing.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missing).hasMessage("Employee was not found: e1");
    }

    @Test
    void importExceptionsCarryTheirCodes() {
        InvalidRowException row = new InvalidRowException("bad cell");
        assertThat(row.getCode()).isEqualTo(ImportDiagnosticCode.INVALID_ROW);
        assertThat(new InvalidRowException(ImportDiagnosticCode.UNMATCHED_EMAIL, "who"))
                .hasMessage("who");
        assertThat(ImportDiagnosticCode.severityOf(null)).isNull();
        assertThat(ImportDiagnosticCode.severityOf("INVALID_ROW")).isEqualTo(DiagnosticSeverity.ERROR);
        assertThat(ImportDiagnosticCode.severityOf("not-a-code")).isEqualTo(DiagnosticSeverity.WARNING);
        assertThat(DiagnosticSeverity.values()).contains(DiagnosticSeverity.INFO);

        ImportFormatException file = new ImportFormatException("unreadable");
        assertThat(file.getCode()).isEqualTo("invalid-import-file");
        assertThat(file.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
    }
}
