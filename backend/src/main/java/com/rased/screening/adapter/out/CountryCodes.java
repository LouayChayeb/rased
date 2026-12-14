package com.rased.screening.adapter.out;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Turns a country as the lists write it ("Tunisia", "Syrian Arab Republic") into an ISO 3166
 * alpha-2 code ("TN", "SY"), so it can be compared with the code a payment channel sends.
 * Unknown names give empty: an unknown nationality is ignored, never treated as different.
 */
final class CountryCodes {

    /** Official UN/OFAC spellings that differ from Java's English country names. */
    private static final Map<String, String> EXTRA = Map.ofEntries(
            Map.entry("syrian arab republic", "SY"),
            Map.entry("iran (islamic republic of)", "IR"),
            Map.entry("iran, islamic republic of", "IR"),
            Map.entry("russian federation", "RU"),
            Map.entry("democratic people's republic of korea", "KP"),
            Map.entry("korea, north", "KP"),
            Map.entry("republic of korea", "KR"),
            Map.entry("korea, south", "KR"),
            Map.entry("viet nam", "VN"),
            Map.entry("lao people's democratic republic", "LA"),
            Map.entry("libyan arab jamahiriya", "LY"),
            Map.entry("united states of america", "US"),
            Map.entry("united kingdom of great britain and northern ireland", "GB"),
            Map.entry("united republic of tanzania", "TZ"),
            Map.entry("bolivia (plurinational state of)", "BO"),
            Map.entry("venezuela (bolivarian republic of)", "VE"),
            Map.entry("state of palestine", "PS"),
            Map.entry("palestinian", "PS"),
            Map.entry("congo, democratic republic of the", "CD"),
            Map.entry("democratic republic of the congo", "CD"),
            Map.entry("burma", "MM"),
            Map.entry("turkey", "TR"));

    private static final Set<String> ISO = Set.of(Locale.getISOCountries());

    private static final Map<String, String> BY_NAME = byName();

    private CountryCodes() {}

    static Optional<String> toIsoCode(String country) {
        if (country == null || country.isBlank()) {
            return Optional.empty();
        }
        String trimmed = country.strip();
        if (trimmed.length() == 2 && ISO.contains(trimmed.toUpperCase(Locale.ROOT))) {
            return Optional.of(trimmed.toUpperCase(Locale.ROOT));
        }
        return Optional.ofNullable(BY_NAME.get(key(trimmed)));
    }

    private static Map<String, String> byName() {
        var map = new HashMap<String, String>();
        for (String code : ISO) {
            map.put(key(Locale.of("", code).getDisplayCountry(Locale.ENGLISH)), code);
        }
        EXTRA.forEach((name, code) -> map.put(key(name), code));
        return Map.copyOf(map);
    }

    private static String key(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .strip();
    }
}
