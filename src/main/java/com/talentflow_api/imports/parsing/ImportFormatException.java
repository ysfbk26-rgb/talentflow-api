package com.talentflow_api.imports.parsing;

import com.talentflow_api.common.error.DomainException;
import org.springframework.http.HttpStatus;

/** The whole file is unusable (unsupported format, unreadable content or missing headers). */
public class ImportFormatException extends DomainException {

    public ImportFormatException(String message) {
        super("invalid-import-file", HttpStatus.UNPROCESSABLE_CONTENT, message);
    }
}
