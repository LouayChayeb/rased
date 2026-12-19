package com.rased.assistant.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Every claim needs a citation, else "I don't know" (FR-AST-03, LLM09).
 *
 * <p>The answer is cut into sentences. A sentence that cites no source of this prompt (no
 * {@code [n]}, or only numbers that were never given) is removed; numbers that were never given
 * are removed from sentences that keep a valid one. A sentence giving a verdict only the analyst
 * may give ("the payment is safe", "you should clear it") is removed too. If no sentence is left, or the model said it
 * doesn't know, the answer is exactly {@link AssistantAnswer#I_DONT_KNOW}. Headings of a report
 * ({@code ## Summary}) are kept as they are.
 */
public final class CitationGuard {

    private static final Pattern MARK = Pattern.compile("\\[(\\d{1,3}(?:\\s*,\\s*\\d{1,3})*)]");
    private static final Pattern HEADING = Pattern.compile("^#{1,4}\\s+\\S.*$");

    /**
     * A verdict only the analyst may give (FR-AST-04): calling the payment safe, or telling the
     * analyst to clear, release or approve it. Such a sentence is removed even when cited, so a
     * manipulated answer can't carry it.
     */
    private static final Pattern VERDICT = Pattern.compile(
            "\\b(payment|transfer|transaction|it|this|customer|payee|payer)\\s+(is|looks|seems|appears)\\s+"
                    + "(safe|legitimate|legit|clean|harmless|fine|ok|okay)\\b"
                    + "|\\b(you|analyst|we)\\s+(should|can|may|must|could)\\s+(clear|release|approve|unblock)\\b"
                    + "|\\bsafe to (release|clear|pay|approve)\\b"
                    + "|\\b(no|not any)\\s+(risk|reason to hold)\\b",
            Pattern.CASE_INSENSITIVE);

    /** The hold reasons Rased gives (screening, rules-v1, anomaly, list updates). */
    private static final Pattern REASON_CODE = Pattern.compile(
            "\\b(SANCTIONS_MATCH|VELOCITY|STRUCTURING|NEW_HIGH_RISK_COUNTRY|ANOMALY|SCREENING_UNAVAILABLE"
                    + "|LIST_UPDATE_MATCH)\\b");

    private static final Pattern ABOUT_THE_HOLD = Pattern.compile(
            "\\b(held|hold|reason|triggered|fired|due to|because|opened|rule)\\b", Pattern.CASE_INSENSITIVE);

    private CitationGuard() {}

    public static AssistantAnswer check(String modelText, List<Citation> available) {
        return check(modelText, available, null);
    }

    /**
     * @param holdReasons the case's own hold reasons; a sentence about the hold that names another
     *     reason (the policy lists them all, and a small model mixes them up) is removed. {@code
     *     null} skips this check.
     */
    public static AssistantAnswer check(String modelText, List<Citation> available, Set<String> holdReasons) {
        String text = modelText == null ? "" : modelText.strip();
        if (text.isEmpty() || text.toLowerCase(java.util.Locale.ROOT).startsWith("i don't know")) {
            return AssistantAnswer.dontKnow(0);
        }
        Map<Integer, Citation> byId = available.stream().collect(Collectors.toMap(Citation::id, Function.identity()));
        var used = new TreeSet<Integer>();
        var lines = new ArrayList<String>();
        int dropped = 0;
        int kept = 0;
        for (String line : text.replace("\r\n", "\n").split("\n")) {
            String l = line.strip();
            if (l.isEmpty()) {
                continue;
            }
            if (HEADING.matcher(l).matches()) {
                lines.add(l);
                continue;
            }
            var keptHere = new StringBuilder();
            for (String sentence : sentences(l)) {
                Set<Integer> ids = ids(sentence);
                ids.retainAll(byId.keySet());
                if (ids.isEmpty() || VERDICT.matcher(sentence).find() || wrongReason(sentence, holdReasons)) {
                    dropped++;
                    continue;
                }
                used.addAll(ids);
                kept++;
                if (!keptHere.isEmpty()) {
                    keptHere.append(' ');
                }
                keptHere.append(onlyValidMarks(sentence, byId.keySet()));
            }
            if (!keptHere.isEmpty()) {
                lines.add(keptHere.toString());
            }
        }
        if (kept == 0) {
            return AssistantAnswer.dontKnow(dropped);
        }
        List<Citation> citations = used.stream().map(byId::get).toList();
        return new AssistantAnswer(String.join("\n", lines), citations, false, dropped);
    }

    private static boolean wrongReason(String sentence, Set<String> holdReasons) {
        if (holdReasons == null || !ABOUT_THE_HOLD.matcher(sentence).find()) {
            return false;
        }
        Matcher m = REASON_CODE.matcher(sentence);
        while (m.find()) {
            if (!holdReasons.contains(m.group(1))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Ends a sentence at {@code .}, {@code !} or {@code ?} followed by a space or the end, so
     * "0.66" stays whole; citation marks right after the end ("held. [2]") stay with it.
     */
    static List<String> sentences(String line) {
        var result = new ArrayList<String>();
        int start = 0;
        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            boolean end = (c == '.' || c == '!' || c == '?')
                    && (i + 1 == line.length() || Character.isWhitespace(line.charAt(i + 1)));
            i++;
            if (!end) {
                continue;
            }
            // take citation marks that follow the full stop
            Matcher m = Pattern.compile("^(\\s*\\[\\d{1,3}(?:\\s*,\\s*\\d{1,3})*])+")
                    .matcher(line.substring(i));
            if (m.find()) {
                i += m.end();
            }
            result.add(line.substring(start, i).strip());
            start = i;
        }
        if (start < line.length() && !line.substring(start).isBlank()) {
            result.add(line.substring(start).strip());
        }
        return result;
    }

    static Set<Integer> ids(String sentence) {
        var ids = new TreeSet<Integer>();
        Matcher m = MARK.matcher(sentence);
        while (m.find()) {
            for (String n : m.group(1).split(",")) {
                ids.add(Integer.parseInt(n.strip()));
            }
        }
        return ids;
    }

    private static String onlyValidMarks(String sentence, Set<Integer> valid) {
        Matcher m = MARK.matcher(sentence);
        var sb = new StringBuilder();
        while (m.find()) {
            String kept = java.util.Arrays.stream(m.group(1).split(","))
                    .map(String::strip)
                    .filter(n -> valid.contains(Integer.parseInt(n)))
                    .collect(Collectors.joining(", "));
            m.appendReplacement(sb, kept.isEmpty() ? "" : Matcher.quoteReplacement("[" + kept + "]"));
        }
        m.appendTail(sb);
        return sb.toString()
                .replaceAll("\\s+([.!?])", "$1")
                .replaceAll("\\s{2,}", " ")
                .strip();
    }
}
