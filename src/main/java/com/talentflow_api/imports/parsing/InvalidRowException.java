package com.talentflow_api.imports.parsing;

import com.talentflow_api.imports.service.ImportDiagnosticCode;

/** A single row cannot be imported; the batch continues and the row is recorded as rejected. */
public class InvalidRowException extends RuntimeException {

    private final ImportDiagnosticCode code;

    public InvalidRowException(String message) {
        this(ImportDiagnosticCode.INVALID_ROW, message);
    }

    public InvalidRowException(ImportDiagnosticCode code, String message) {
        super(message);
        this.code = code;
    }

    public ImportDiagnosticCode getCode() {
        return code;
    }
}
