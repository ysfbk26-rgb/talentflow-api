package com.talentflow_api.common.text;

import java.util.Locale;
import java.util.Optional;

/**
 * Email normalization used for every identity comparison: trimmed and lower-cased, blank means absent.
 */
public final class Emails {

    private Emails() {}

    public static Optional<String> normalize(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.strip();
        return trimmed.isEmpty() ? Optional.empty() : Optional.of(trimmed.toLowerCase(Locale.ROOT));
    }

    public static String normalizeOrNull(String raw) {
        return normalize(raw).orElse(null);
    }
}
