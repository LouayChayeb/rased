package com.rased.lists.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One listed person or organisation, as parsed from a list file.
 *
 * @param sourceRef the list's own identifier (OFAC uid, UN reference number)
 * @param type individual, entity, vessel or aircraft
 * @param primaryName main name as written in the list
 * @param aliases other names (a.k.a., original script), may be empty
 * @param dateOfBirth full date of birth when the list gives one
 * @param birthYear year of birth when known (also set when only the year is given)
 * @param nationalities countries as written in the list, may be empty
 */
public record ListEntry(
        String sourceRef,
        EntityType type,
        String primaryName,
        List<String> aliases,
        Optional<LocalDate> dateOfBirth,
        Optional<Integer> birthYear,
        List<String> nationalities) {

    public ListEntry {
        Objects.requireNonNull(sourceRef, "sourceRef");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(primaryName, "primaryName");
        if (primaryName.isBlank()) {
            throw new IllegalArgumentException("primaryName is blank for " + sourceRef);
        }
        aliases = List.copyOf(aliases);
        Objects.requireNonNull(dateOfBirth, "dateOfBirth");
        Objects.requireNonNull(birthYear, "birthYear");
        nationalities = List.copyOf(nationalities);
    }
}
