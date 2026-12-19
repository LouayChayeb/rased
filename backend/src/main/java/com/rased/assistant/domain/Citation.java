package com.rased.assistant.domain;

import java.util.Optional;

/**
 * A numbered source the answer may cite as {@code [n]}.
 *
 * @param ref e.g. {@code corpus/screening-policy.md#4.2} or {@code case/<id>#evidence/0}
 * @param version the corpus document's SHA-256; empty for case data
 */
public record Citation(int id, Kind kind, String ref, Optional<String> version) {

    public enum Kind {
        /** The payment's own fields (the DATA block). */
        PAYMENT,
        /** What Rased computed for this case: scores, rule hits, versions. */
        EVIDENCE,
        /** A section of the reviewed corpus. */
        POLICY
    }
}
