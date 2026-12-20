package com.rased.lists.domain;

import com.rased.lists.domain.XmlRecords.Node;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Parses the UN Security Council consolidated list XML. Each {@code <INDIVIDUAL>} or {@code
 * <ENTITY>} becomes one {@link ListEntry}. FIRST_NAME..FOURTH_NAME form the primary name; aliases
 * and the name in original script (often Arabic) become aliases.
 */
public final class UnConsolidatedParser implements ListParser {

    private static final List<String> NAME_PARTS = List.of("FIRST_NAME", "SECOND_NAME", "THIRD_NAME", "FOURTH_NAME");

    @Override
    public ListSource source() {
        return ListSource.UN_CONSOLIDATED;
    }

    @Override
    public List<ListEntry> parse(byte[] file) {
        var entries = new ArrayList<ListEntry>();
        XmlRecords.forEach(file, Set.of("INDIVIDUAL", "ENTITY"), node -> entries.add(toEntry(node)));
        if (entries.isEmpty()) {
            throw new ListParseException("no INDIVIDUAL or ENTITY elements found");
        }
        return entries;
    }

    private static ListEntry toEntry(Node e) {
        boolean individual = e.name().equals("INDIVIDUAL");
        String ref = e.text("REFERENCE_NUMBER")
                .or(() -> e.text("DATAID"))
                .orElseThrow(() -> new ListParseException(e.name() + " without REFERENCE_NUMBER or DATAID"));

        String name = NAME_PARTS.stream().map(e::text).flatMap(Optional::stream).collect(Collectors.joining(" "));
        if (name.isBlank()) {
            throw new ListParseException(e.name() + " " + ref + " has no name");
        }

        List<Node> aliasNodes = e.children(individual ? "INDIVIDUAL_ALIAS" : "ENTITY_ALIAS");
        Stream<String> aliasNames = aliasNodes.stream()
                .filter(a -> !isLowQuality(a))
                .map(a -> a.text("ALIAS_NAME"))
                .flatMap(Optional::stream);
        List<String> weakAliases = aliasNodes.stream()
                .filter(UnConsolidatedParser::isLowQuality)
                .map(a -> a.text("ALIAS_NAME"))
                .flatMap(Optional::stream)
                .distinct()
                .toList();
        List<String> aliases = Stream.concat(e.text("NAME_ORIGINAL_SCRIPT").stream(), aliasNames)
                .distinct()
                .toList();

        Optional<Node> dob = e.children("INDIVIDUAL_DATE_OF_BIRTH").stream().findFirst();
        Optional<String> fullDate = dob.flatMap(d -> d.text("DATE"));
        Optional<Integer> year = fullDate.flatMap(ListDates::year)
                .or(() -> dob.flatMap(d -> d.text("YEAR")).flatMap(ListDates::year))
                .or(() -> dob.flatMap(d -> d.text("FROM_YEAR")).flatMap(ListDates::year));

        List<String> nationalities = e.children("NATIONALITY").stream()
                .flatMap(n -> n.children("VALUE").stream())
                .map(XmlRecords.Node::text)
                .filter(t -> !t.isBlank())
                .toList();

        return new ListEntry(
                ref,
                individual ? EntityType.INDIVIDUAL : EntityType.ENTITY,
                name,
                aliases,
                fullDate.flatMap(ListDates::fullDate),
                year,
                nationalities,
                weakAliases);
    }

    /** The UN marks aliases that may not be enough to identify someone as "Low" quality. */
    private static boolean isLowQuality(Node alias) {
        return alias.text("QUALITY").map(q -> q.equalsIgnoreCase("low")).orElse(false);
    }
}
