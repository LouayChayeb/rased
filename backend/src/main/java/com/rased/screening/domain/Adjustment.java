package com.rased.screening.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * A secondary check that lowered the name score (FR-SCR-03), kept as evidence.
 *
 * @param kind which check
 * @param delta what it did to the score (negative)
 * @param detail what was compared, without personal data, e.g. "birth years 1971 and 1991"
 */
public record Adjustment(Kind kind, BigDecimal delta, String detail) {

    public enum Kind {
        BIRTH_YEAR_DIFFERS,
        NATIONALITY_DIFFERS,
        /** The names share only some of their words, e.g. a one-word alias inside a longer name. */
        PARTIAL_NAME,
        /** Every word the names share is common in the lists (Mohamed, Ali), and the names differ. */
        COMMON_WORDS_ONLY
    }

    public Adjustment {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(delta, "delta");
        Objects.requireNonNull(detail, "detail");
    }
}
