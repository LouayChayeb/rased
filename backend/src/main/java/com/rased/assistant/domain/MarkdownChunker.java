package com.rased.assistant.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Splits a corpus Markdown file into chunks, one per {@code ##}/{@code ###} section (ADR-0010:
 * chunk by section, so a citation points to a section a person can open and read).
 *
 * <p>The file starts with front matter ({@code title}, {@code access}). A heading starts with its
 * section ID: {@code ## 4.2 Name match hold} gives section {@code 4.2}, {@code ## R.16 Wire
 * transfers} gives {@code R.16}, {@code ## STRUCTURING Payments …} gives {@code STRUCTURING}. A
 * section longer than {@link #MAX_CHARS} is cut at paragraph ends into several chunks with the
 * same ID. Text before the first section heading (the introduction) is section {@code intro}.
 */
public final class MarkdownChunker {

    /** About 300 tokens: small enough that a few chunks fit in a small model's prompt. */
    public static final int MAX_CHARS = 1500;

    private static final Pattern HEADING = Pattern.compile("^(#{1,3})\\s+(.+?)\\s*$");
    private static final Pattern SECTION_ID =
            Pattern.compile("^((?:[A-Z]{1,3}\\.)?\\d+(?:\\.\\d+)*|[A-Z][A-Z_]{2,})\\s+(.+)$");

    private MarkdownChunker() {}

    public static CorpusDocument parse(String path, String checksum, String markdown) {
        String text = markdown.replace("\r\n", "\n");
        if (!text.startsWith("---\n")) {
            throw new CorpusException(path + " has no front matter (--- title/access ---)");
        }
        int end = text.indexOf("\n---\n", 3);
        if (end < 0) {
            throw new CorpusException(path + " front matter is not closed with ---");
        }
        String title = null;
        AccessScope access = null;
        for (String line : text.substring(4, end).split("\n")) {
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String key = line.substring(0, colon).strip().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).strip();
            if (key.equals("title")) {
                title = value;
            } else if (key.equals("access")) {
                access = AccessScope.parse(value);
            }
        }
        if (title == null || title.isEmpty() || access == null) {
            throw new CorpusException(path + " front matter needs title and access");
        }
        return new CorpusDocument(path, title, access, checksum, chunks(path, text.substring(end + 5)));
    }

    private static List<CorpusChunk> chunks(String path, String body) {
        var chunks = new ArrayList<CorpusChunk>();
        Set<String> seen = new LinkedHashSet<>();
        String section = "intro";
        String heading = "";
        var current = new StringBuilder();
        for (String line : body.split("\n", -1)) {
            var h = HEADING.matcher(line);
            if (h.matches() && h.group(1).length() >= 2) {
                add(chunks, section, heading, current);
                var id = SECTION_ID.matcher(h.group(2));
                if (!id.matches()) {
                    throw new CorpusException(path + ": heading '" + h.group(2)
                            + "' must start with a section ID (4.2, R.16, RULE_NAME)");
                }
                section = id.group(1);
                heading = id.group(2);
                if (!seen.add(section)) {
                    throw new CorpusException(path + ": section " + section + " appears twice");
                }
                current.setLength(0);
            } else if (!(h.matches() && h.group(1).length() == 1)) {
                current.append(line).append('\n');
            }
        }
        add(chunks, section, heading, current);
        return chunks;
    }

    /** Adds the section's text, cut at paragraph ends when it is long. Empty sections add nothing. */
    private static void add(List<CorpusChunk> chunks, String section, String heading, StringBuilder text) {
        var part = new StringBuilder();
        for (String paragraph : text.toString().strip().split("\n\\s*\n")) {
            String p = paragraph.strip().replaceAll("\\s*\n\\s*", " ");
            if (p.isEmpty()) {
                continue;
            }
            if (!part.isEmpty() && part.length() + p.length() + 2 > MAX_CHARS) {
                chunks.add(new CorpusChunk(chunks.size(), section, heading, part.toString()));
                part.setLength(0);
            }
            if (!part.isEmpty()) {
                part.append("\n\n");
            }
            part.append(p);
        }
        if (!part.isEmpty()) {
            chunks.add(new CorpusChunk(chunks.size(), section, heading, part.toString()));
        }
    }
}
