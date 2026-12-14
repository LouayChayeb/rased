package com.rased.lists.api;

import com.rased.shared.ListVersionId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Published when a new list version becomes current, in the same transaction that switches the
 * database pointer (FR-LST-04). Screening re-screens known counterparties against {@code added}
 * (US-03). {@code added} is empty for the first version of a list and when no names were added.
 *
 * @param versionId the version now current
 * @param previous the version it replaced; empty for the first version of a list
 * @param added entries that are new, or that gained names; only the new names are listed
 */
public record ListVersionPublished(ListVersionId versionId, Optional<ListVersionId> previous, List<AddedEntry> added) {

    public ListVersionPublished {
        Objects.requireNonNull(versionId, "versionId");
        Objects.requireNonNull(previous, "previous");
        added = List.copyOf(added);
    }

    /**
     * An entry with names the previous version didn't have.
     *
     * @param entryRef the entry's reference in the list
     * @param names the new names (primary or aliases), as the list writes them; at least one
     * @param birthYear year of birth when the list gives one
     * @param nationalities ISO 3166 alpha-2 codes; empty when unknown
     */
    public record AddedEntry(
            String entryRef, List<String> names, Optional<Integer> birthYear, List<String> nationalities) {

        public AddedEntry {
            Objects.requireNonNull(entryRef, "entryRef");
            names = List.copyOf(names);
            if (names.isEmpty()) {
                throw new IllegalArgumentException("added entry " + entryRef + " has no names");
            }
            Objects.requireNonNull(birthYear, "birthYear");
            nationalities = List.copyOf(nationalities);
        }
    }
}
