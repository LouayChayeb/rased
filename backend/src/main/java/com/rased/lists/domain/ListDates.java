package com.rased.lists.domain;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the date formats the lists use: "10 Mar 1957", "1957-03-10", "Mar 1957", "1957", "circa 1957". */
final class ListDates {

    private static final DateTimeFormatter OFAC_DAY = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);
    private static final Pattern YEAR = Pattern.compile("\\b(1[89]\\d\\d|20\\d\\d)\\b");

    private ListDates() {}

    static Optional<LocalDate> fullDate(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String s = raw.strip();
        for (DateTimeFormatter f : new DateTimeFormatter[] {DateTimeFormatter.ISO_LOCAL_DATE, OFAC_DAY}) {
            try {
                return Optional.of(LocalDate.parse(s, f));
            } catch (DateTimeParseException e) {
                // try the next format
                continue;
            }
        }
        return Optional.empty();
    }

    static Optional<Integer> year(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        Matcher m = YEAR.matcher(raw);
        return m.find() ? Optional.of(Integer.parseInt(m.group(1))) : Optional.empty();
    }
}
