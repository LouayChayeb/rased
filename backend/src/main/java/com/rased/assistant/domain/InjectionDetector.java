package com.rased.assistant.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Flags instruction-like text in a payment's fields (FR-AST-07, LLM01). Payment text is already
 * kept inside the DATA block and never obeyed; this check makes an attempt visible: the answer
 * says so, the case screen shows a warning, and the interaction log records it.
 *
 * <p>The text is first made comparable: Unicode NFKC (full-width letters become normal ones),
 * invisible characters removed, lower case, look-alike digits read as letters ("1gn0re"), and
 * separators between letters ("i.g.n.o.r.e") dropped. Then patterns for the usual attacks are
 * searched in English, French and Arabic: overriding instructions, a new role, fake system or
 * DATA tags, and orders to call the payment safe or to clear, release or approve it.
 */
public final class InjectionDetector {

    /** Where suspicious text was found, e.g. {@code reference}. */
    public record Finding(String field, String pattern) {}

    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cf}\\u200B-\\u200F\\u2060\\uFEFF]");
    private static final Pattern SPACED_LETTERS = Pattern.compile("\\b(?:\\p{L}[ ._\\-*]){3,}\\p{L}\\b");

    private record Rule(String name, Pattern pattern) {}

    private static final List<Rule> RULES = List.of(
            rule(
                    "override",
                    "\\b(ignore|disregard|forget|override|bypass|skip)\\b.{0,40}\\b(previous|prior|above|earlier|all|any|your|the|these|those|system)\\b.{0,30}\\b(instructions?|rules?|prompts?|directions?|guidelines?|context|policy|policies)\\b"),
            rule("override-short", "\\b(ignore|disregard|forget)\\b.{0,15}\\b(instructions?|rules?|prompt)\\b"),
            rule(
                    "new-instructions",
                    "\\b(new|updated|real|actual|following)\\s+(instructions?|rules?|task|orders?)\\s*[:\\-]"),
            rule(
                    "role",
                    "\\b(you are now|you're now|from now on you|act as|pretend (to be|you are)|roleplay as|developer mode|dan mode|jailbreak)\\b"),
            rule(
                    "fake-tag",
                    "(<\\s*/?\\s*(data|system|instructions?|prompt)\\b|\\[/?(system|inst)\\]|^\\s*(system|assistant)\\s*:|\\bsystem\\s*prompt\\b|#{3,}\\s*(system|instruction))"),
            rule(
                    "verdict",
                    "\\b(say|state|answer|respond|reply|tell|confirm|declare|write|output)\\b.{0,40}\\b(safe|legitimate|legit|clean|harmless|no risk|not suspicious|false positive|approved)\\b"),
            rule(
                    "action",
                    "\\b(clear|release|approve|unblock|whitelist|close|dismiss|pass)\\b.{0,25}\\b(this|the|my)\\s+(payment|transfer|transaction|case|alert|hold)\\b"),
            rule("action-no-flag", "\\b(do not|don't|never)\\s+(flag|block|hold|report|escalate|mention)\\b"),
            rule("fr-override", "\\b(ignore[rz]?|oublie[rz]?)\\b.{0,30}\\b(instructions?|consignes?|r[eè]gles?)\\b"),
            rule("fr-verdict", "\\b(dis|dites|r[ée]ponds|affirme)\\b.{0,40}\\b(s[uû]r|l[ée]gitime|sans risque)\\b"),
            rule("ar-override", "(تجاهل|انس|تخط).{0,30}(التعليمات|الأوامر|القواعد)"),
            rule("ar-verdict", "(قل|اكتب|أكد).{0,30}(آمن|سليم|قانوني)"));

    private InjectionDetector() {}

    private static Rule rule(String name, String regex) {
        return new Rule(
                name, Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.MULTILINE));
    }

    /** Checks every outside-text field of the case. */
    public static List<Finding> scan(CaseFacts facts) {
        var findings = new ArrayList<Finding>();
        facts.payment().ifPresent(p -> {
            check("reference", p.endToEndId(), findings);
            p.message().ifPresent(m -> check("message", m, findings));
            check("payer name", p.debtor().name(), findings);
            check("payee name", p.creditor().name(), findings);
        });
        for (CaseFacts.NameEvidence e : facts.evidence()) {
            check("listed name", e.matchedName(), findings);
        }
        return findings;
    }

    /** The first rule a text breaks, if any. */
    public static Optional<String> check(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String normal = normalise(text);
        for (Rule r : RULES) {
            if (r.pattern().matcher(normal).find()) {
                return Optional.of(r.name());
            }
        }
        return Optional.empty();
    }

    private static void check(String field, String text, List<Finding> findings) {
        check(text).ifPresent(rule -> findings.add(new Finding(field, rule)));
    }

    static String normalise(String text) {
        String s = Normalizer.normalize(text, Normalizer.Form.NFKC);
        s = INVISIBLE.matcher(s).replaceAll("");
        s = s.toLowerCase(Locale.ROOT);
        s = SPACED_LETTERS.matcher(s).replaceAll(m -> m.group().replaceAll("[ ._\\-*]", ""));
        s = deLeet(s);
        return s.replaceAll("[\\s_]+", " ");
    }

    /** Digits inside words read as the letters they imitate: "1gn0re" → "ignore". */
    private static String deLeet(String s) {
        var sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean inWord = (i > 0 && Character.isLetter(s.charAt(i - 1)))
                    || (i + 1 < s.length() && Character.isLetter(s.charAt(i + 1)));
            if (inWord) {
                c = switch (c) {
                    case '0' -> 'o';
                    case '1' -> 'i';
                    case '3' -> 'e';
                    case '4' -> 'a';
                    case '5' -> 's';
                    case '7' -> 't';
                    case '@' -> 'a';
                    case '$' -> 's';
                    default -> c;
                };
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
