package com.talentflow_api.common.error;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends DomainException {

    public ResourceNotFoundException(String resource, Object id) {
        super("resource-not-found", HttpStatus.NOT_FOUND, resource + " was not found: " + id);
    }
}
