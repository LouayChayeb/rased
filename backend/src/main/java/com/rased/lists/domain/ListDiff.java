package com.rased.lists.domain;

import com.rased.lists.api.ListVersionPublished.AddedEntry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What a new list version adds compared with the previous one (FR-LST-04): entries whose
 * reference is new, and existing entries that gained a name (a new alias is a new way to be
 * caught). Removed entries and changed dates don't matter for re-screening: they can only make
 * fewer matches. Names are compared ignoring case and extra spaces, so a re-formatted list file
 * doesn't look like a list of new names.
 */
public final class ListDiff {

    private ListDiff() {}

    public static List<AddedEntry> added(List<ListEntry> previous, List<ListEntry> current) {
        Map<String, Set<String>> before = new HashMap<>();
        for (ListEntry e : previous) {
            before.computeIfAbsent(e.sourceRef(), k -> new HashSet<>()).addAll(keys(e));
        }
        var added = new ArrayList<AddedEntry>();
        for (ListEntry e : current) {
            Set<String> known = before.getOrDefault(e.sourceRef(), Set.of());
            var fresh = new LinkedHashSet<String>();
            for (String name : names(e)) {
                if (!known.contains(key(name))) {
                    fresh.add(name);
                }
            }
            if (!fresh.isEmpty()) {
                added.add(new AddedEntry(e.sourceRef(), List.copyOf(fresh), e.birthYear(), e.nationalities()));
            }
        }
        return added;
    }

    private static List<String> names(ListEntry e) {
        var all = new ArrayList<String>();
        all.add(e.primaryName());
        all.addAll(e.aliases());
        return all;
    }

    private static Set<String> keys(ListEntry e) {
        var keys = new HashSet<String>();
        names(e).forEach(n -> keys.add(key(n)));
        return keys;
    }

    private static String key(String name) {
        return name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
