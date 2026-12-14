package com.rased.shared;

import java.util.Objects;

/**
 * Identifies one immutable version of one sanctions list, for example {@code UN_CONSOLIDATED#118}.
 * Every screening decision records the list version it used (ADR-0006).
 *
 * @param source list source code, e.g. {@code OFAC_SDN}
 * @param sequence 1 for the first version of that source, then +1 per changed download
 */
public record ListVersionId(String source, long sequence) {

    public ListVersionId {
        Objects.requireNonNull(source, "source");
        if (source.isBlank()) {
            throw new IllegalArgumentException("source is blank");
        }
        if (sequence < 1) {
            throw new IllegalArgumentException("sequence must be >= 1");
        }
    }

    @Override
    public String toString() {
        return source + "#" + sequence;
    }
}
