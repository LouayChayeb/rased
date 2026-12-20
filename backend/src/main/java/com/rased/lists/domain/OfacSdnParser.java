package com.rased.lists.domain;

import com.rased.lists.domain.XmlRecords.Node;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Parses OFAC's SDN.XML ("SDN List XML" format from the Sanctions List Service). Each {@code
 * <sdnEntry>} becomes one {@link ListEntry}: firstName + lastName is the primary name, every
 * {@code <aka>} is an alias, the main date of birth and nationalities are kept.
 */
public final class OfacSdnParser implements ListParser {

    @Override
    public ListSource source() {
        return ListSource.OFAC_SDN;
    }

    @Override
    public List<ListEntry> parse(byte[] file) {
        var entries = new ArrayList<ListEntry>();
        XmlRecords.forEach(file, Set.of("sdnEntry"), node -> entries.add(toEntry(node)));
        if (entries.isEmpty()) {
            throw new ListParseException("no sdnEntry elements found");
        }
        return entries;
    }

    private static ListEntry toEntry(Node e) {
        String uid = e.text("uid").orElseThrow(() -> new ListParseException("sdnEntry without uid"));
        String name = fullName(e).orElseThrow(() -> new ListParseException("sdnEntry " + uid + " has no name"));

        List<String> aliases = e.descendants("aka").stream()
                .filter(a -> !isWeak(a))
                .map(OfacSdnParser::fullName)
                .flatMap(Optional::stream)
                .toList();
        List<String> weakAliases = e.descendants("aka").stream()
                .filter(OfacSdnParser::isWeak)
                .map(OfacSdnParser::fullName)
                .flatMap(Optional::stream)
                .toList();

        Optional<String> dob = e.descendants("dateOfBirthItem").stream()
                .sorted((a, b) -> Boolean.compare(isMain(b), isMain(a)))
                .map(d -> d.text("dateOfBirth"))
                .flatMap(Optional::stream)
                .findFirst();

        List<String> nationalities = e.descendants("nationality").stream()
                .map(n -> n.text("country"))
                .flatMap(Optional::stream)
                .toList();

        return new ListEntry(
                uid,
                type(e.text("sdnType").orElse("")),
                name,
                aliases,
                dob.flatMap(ListDates::fullDate),
                dob.flatMap(ListDates::year),
                nationalities,
                weakAliases);
    }

    /**
     * OFAC marks broad or generic aliases as "weak" ("a relatively broad or generic alias that may
     * generate a large volume of false hits", FAQ 122) and does not expect them to be screened on
     * their own (FAQ 124).
     */
    private static boolean isWeak(Node aka) {
        return aka.text("category").map(c -> c.equalsIgnoreCase("weak")).orElse(false);
    }

    private static Optional<String> fullName(Node n) {
        String joined =
                (n.text("firstName").orElse("") + " " + n.text("lastName").orElse("")).strip();
        return joined.isEmpty() ? Optional.empty() : Optional.of(joined);
    }

    private static boolean isMain(Node dobItem) {
        return dobItem.text("mainEntry").map(Boolean::parseBoolean).orElse(false);
    }

    private static EntityType type(String sdnType) {
        return switch (sdnType.toLowerCase(Locale.ROOT)) {
            case "individual" -> EntityType.INDIVIDUAL;
            case "vessel" -> EntityType.VESSEL;
            case "aircraft" -> EntityType.AIRCRAFT;
            default -> EntityType.ENTITY;
        };
    }
}
