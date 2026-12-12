package com.talentflow_api.catalogue.domain;

import java.util.Locale;
import java.util.Optional;

public enum ProviderCode {
    IFCAM,
    LINKEDIN,
    PLURALSIGHT;

    /** Maps the provider labels used in the source files (IFCAM, LinkedIn, Pluralsight). */
    public static Optional<ProviderCode> fromSourceLabel(String label) {
        if (label == null) {
            return Optional.empty();
        }
        return switch (label.strip().toLowerCase(Locale.ROOT)) {
            case "ifcam" -> Optional.of(IFCAM);
            case "linkedin", "linkedin learning" -> Optional.of(LINKEDIN);
            case "pluralsight" -> Optional.of(PLURALSIGHT);
            default -> Optional.empty();
        };
    }
}
