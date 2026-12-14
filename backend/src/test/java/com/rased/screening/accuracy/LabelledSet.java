package com.rased.screening.accuracy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Reads labelled-pairs.csv (quoted CSV: id, name_a, name_b, label, kind). */
final class LabelledSet {

    record Row(int id, String nameA, String nameB, boolean match, String kind) {}

    private LabelledSet() {}

    static List<Row> load() throws IOException {
        List<String> lines = Files.readAllLines(LabelledSetGenerator.FILE, StandardCharsets.UTF_8);
        var rows = new ArrayList<Row>();
        for (String line : lines.subList(1, lines.size())) {
            List<String> f = split(line);
            rows.add(new Row(
                    Integer.parseInt(f.get(0)), f.get(1), f.get(2), f.get(3).equals("1"), f.get(4)));
        }
        return rows;
    }

    private static List<String> split(String line) {
        var fields = new ArrayList<String>();
        var cur = new StringBuilder();
        boolean quoted = false;
        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            boolean escapedQuote = quoted && c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"';
            if (escapedQuote) {
                cur.append('"');
                i++;
            } else if (c == '"') {
                quoted = !quoted;
            } else if (c == ',' && !quoted) {
                fields.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
            i++;
        }
        fields.add(cur.toString());
        return fields;
    }
}
