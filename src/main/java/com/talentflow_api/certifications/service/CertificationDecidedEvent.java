package com.talentflow_api.certifications.service;

import java.util.UUID;

/** Published when Training validates or rejects a certification; compliance recalculates after commit. */
public record CertificationDecidedEvent(UUID certificationId, String validationState) {}
