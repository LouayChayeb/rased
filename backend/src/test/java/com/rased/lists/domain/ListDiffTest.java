package com.rased.lists.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.lists.api.ListVersionPublished.AddedEntry;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** TC-03 groundwork (FR-LST-04): which names a new list version adds. */
class ListDiffTest {

    private static ListEntry entry(String ref, String name, String... aliases) {
        return new ListEntry(
                ref, EntityType.ENTITY, name, List.of(aliases), Optional.empty(), Optional.empty(), List.of("SY"));
    }

    @Test
    void newEntry_isAdded_withAllItsNames() {
        var added = ListDiff.added(
                List.of(entry("1", "OLD CO")), List.of(entry("1", "OLD CO"), entry("2", "ACME TRADING", "ACME TR")));

        assertThat(added)
                .containsExactly(
                        new AddedEntry("2", List.of("ACME TRADING", "ACME TR"), Optional.empty(), List.of("SY")));
    }

    @Test
    void newAlias_onAnExistingEntry_isAdded_alone() {
        var added = ListDiff.added(List.of(entry("1", "OLD CO")), List.of(entry("1", "OLD CO", "NEW ALIAS LTD")));

        assertThat(added).singleElement().extracting(AddedEntry::names).isEqualTo(List.of("NEW ALIAS LTD"));
    }

    @Test
    void sameNames_reformatted_orRemovedEntries_addNothing() { // AC-US-03.2
        var added = ListDiff.added(
                List.of(entry("1", "OLD  CO", "Old Alias"), entry("2", "GONE")),
                List.of(entry("1", "old co", "OLD ALIAS")));

        assertThat(added).isEmpty();
    }
}
