package com.rased.assistant.domain;

import java.util.Locale;

/** Who may receive text from a corpus document (FR-AST-05). */
public enum AccessScope {
    /** Analysts, supervisors and admins. */
    ALL,
    /** Supervisors and admins. */
    SUPERVISOR,
    /** Admins only. */
    ADMIN;

    /** The {@code access:} value of a document's front matter. */
    public static AccessScope parse(String value) {
        try {
            return valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new CorpusException("access must be ALL, SUPERVISOR or ADMIN, not " + value);
        }
    }
}
