package com.rased.screening.domain;

import com.rased.shared.ListVersionId;
import com.rased.shared.name.NormalizedName;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A list entry found by the candidate search, ready to be scored.
 *
 * @param listVersion the list version the entry belongs to, e.g. {@code OFAC_SDN#3}
 * @param entryRef the entry's reference in the list (OFAC uid, UN reference number)
 * @param names primary name and aliases, normalised; at least one
 * @param birthYear year of birth when the list gives one
 * @param nationalities ISO 3166 alpha-2 codes; empty when unknown
 */
public record Candidate(
        ListVersionId listVersion,
        String entryRef,
        List<NormalizedName> names,
        Optional<Integer> birthYear,
        Set<String> nationalities) {

    public Candidate {
        Objects.requireNonNull(listVersion, "listVersion");
        Objects.requireNonNull(entryRef, "entryRef");
        names = List.copyOf(names);
        if (names.isEmpty()) {
            throw new IllegalArgumentException("candidate " + entryRef + " has no names");
        }
        Objects.requireNonNull(birthYear, "birthYear");
        nationalities = Set.copyOf(nationalities);
    }
}
