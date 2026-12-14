package com.rased.screening.domain;

import java.util.Collections;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * A person or company name after {@link NameNormalizer}: an order-free set of lowercase ASCII
 * tokens. Connector words are replaced by upper-case markers ({@link #BIN}, {@link #BINT},
 * {@link #ABD}, {@link #AL}) so "ben", "bin" and "ibn" all count as the same thing.
 *
 * @param tokens sorted, unmodifiable token set; never null, may be empty
 */
public record NormalizedName(SortedSet<String> tokens) {

    /** Marker for "son of": ben, bin, ibn, bn, ould. */
    public static final String BIN = "BIN";

    /** Marker for "daughter of": bint, bent. */
    public static final String BINT = "BINT";

    /** Marker for "servant of": abd, abdel, abdul, abdou... */
    public static final String ABD = "ABD";

    /** Marker for the Arabic article: al, el. */
    public static final String AL = "AL";

    public NormalizedName {
        Objects.requireNonNull(tokens, "tokens");
        tokens = Collections.unmodifiableSortedSet(new TreeSet<>(tokens));
    }

    /** True for the upper-case connector markers. */
    public static boolean isMarker(String token) {
        return BIN.equals(token) || BINT.equals(token) || ABD.equals(token) || AL.equals(token);
    }

    /** Tokens that are real name parts, without connector markers. */
    public SortedSet<String> nameTokens() {
        return tokens.stream().filter(t -> !isMarker(t)).collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * Spelling-independent keys: each name token reduced by {@link SpellingKey}, markers kept as
     * they are. "Mohamed", "Muhammad" and the Arabic "mhmd" all give the key "mhmd".
     */
    public SortedSet<String> spellingKeys() {
        return tokens.stream()
                .map(t -> isMarker(t) ? t : SpellingKey.of(t))
                .filter(k -> !k.isEmpty())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    public boolean isEmpty() {
        return tokens.isEmpty();
    }

    /** Tokens joined by single spaces, in sorted order. */
    public String asText() {
        return String.join(" ", tokens);
    }
}
