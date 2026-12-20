package com.rased.shared.name;

import com.ibm.icu.text.Transliterator;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a name as written (any script, any order, with titles and punctuation) into a {@link
 * NormalizedName} that can be compared with names from the sanctions lists (FR-SCR-01, ADR-0007).
 *
 * <p>Steps:
 *
 * <ol>
 *   <li>Unicode NFKC: one code-point form for look-alike characters (ligatures, presentation
 *       forms, full-width letters).
 *   <li>Arabic clean-up before transliteration: the article "ال" is split from its word, and
 *       ta marbuta "ة" and tatweel "ـ" are dropped.
 *   <li>ICU transliteration of any script to Latin, then to plain ASCII (accents removed).
 *   <li>Lowercase; the ayn sign becomes "a"; apostrophes and the hamza sign are removed; other
 *       punctuation becomes a space.
 *   <li>Titles (Dr, Sheikh, Haj...) dropped; connectors replaced by markers (ben/bin/ibn → BIN,
 *       abd/abdel/abdul → ABD, al/el → AL); "abdulrahman" is split into ABD + "rahman".
 *   <li>The result is a set, so word order does not matter.
 * </ol>
 *
 * <p>Pure function: no I/O, no clock, thread-safe. Normalising the text of a result gives the same
 * result again (idempotent; tested with jqwik).
 */
public final class NameNormalizer {

    /**
     * ICU transliterators lock themselves while they work, so one shared instance made every
     * screening thread wait for the others (flight recording of the load test, T-6.1). A few
     * instances, picked by thread, spread that out. Plain ASCII names skip them altogether.
     */
    private static final Transliterator[] TO_ASCII = new Transliterator[8];

    static {
        for (int i = 0; i < TO_ASCII.length; i++) {
            TO_ASCII[i] = Transliterator.getInstance("Any-Latin; Latin-ASCII");
        }
    }

    // Compiled once: String.replaceAll compiles its pattern on every call, which was a fifth of
    // the backend's CPU under load.
    private static final Pattern APOSTROPHES = Pattern.compile("['`ʻʼʿʾ‘’]");
    private static final Pattern NOT_LETTER_OR_DIGIT = Pattern.compile("[^a-z0-9]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    /** Arabic definite article glued to a word of at least two more letters. */
    private static final Pattern ARABIC_ARTICLE = Pattern.compile("(?<![\\p{IsArabic}])ال(?=\\p{IsArabic}{2,})");

    /** "abdulrahman", "abdelkader", "abdallah": ABD prefix + a name of at least 3 letters. */
    private static final Pattern ABD_PREFIX = Pattern.compile("^abd(?:ul|el|al|ol|oul|ou|u|e|i)?([a-z]{3,})$");

    private static final Set<String> TITLES = Set.of(
            "dr",
            "doctor",
            "prof",
            "professor",
            "mr",
            "mrs",
            "ms",
            "miss",
            "mme",
            "mlle",
            "sir",
            "sheikh",
            "shaikh",
            "shaykh",
            "sheik",
            "shaik",
            "cheikh",
            "shykh",
            "haj",
            "hajj",
            "hadj",
            "hajji",
            "hadji",
            "alhaj",
            "alhajj",
            "elhadj",
            "imam",
            "sayyid",
            "sayed",
            "sidi");

    private static final Map<String, String> CONNECTORS = Map.ofEntries(
            Map.entry("ben", NormalizedName.BIN),
            Map.entry("bin", NormalizedName.BIN),
            Map.entry("ibn", NormalizedName.BIN),
            Map.entry("bn", NormalizedName.BIN),
            Map.entry("ould", NormalizedName.BIN),
            Map.entry("bint", NormalizedName.BINT),
            Map.entry("bent", NormalizedName.BINT),
            Map.entry("bnt", NormalizedName.BINT),
            Map.entry("abd", NormalizedName.ABD),
            Map.entry("abdel", NormalizedName.ABD),
            Map.entry("abdul", NormalizedName.ABD),
            Map.entry("abdal", NormalizedName.ABD),
            Map.entry("abdoul", NormalizedName.ABD),
            Map.entry("abdu", NormalizedName.ABD),
            Map.entry("al", NormalizedName.AL),
            Map.entry("el", NormalizedName.AL),
            Map.entry("ul", NormalizedName.AL));

    public NormalizedName normalize(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return new NormalizedName(new TreeSet<>());
        }
        String text = toAscii(rawName);
        text = text.toLowerCase(Locale.ROOT).replace("\u02bf", "a"); // ayn: "a" in Latin (Abd, Ali, Amr)
        text = APOSTROPHES.matcher(text).replaceAll("");
        text = NOT_LETTER_OR_DIGIT.matcher(text).replaceAll(" ").strip();

        var tokens = new TreeSet<String>();
        for (String word : text.split(" ")) {
            if (!word.isEmpty()) {
                addToken(word, tokens);
            }
        }
        return new NormalizedName(tokens);
    }

    /**
     * The name in Latin letters, for display next to the name as written (FR-CAS-05). Same
     * transliteration as {@link #normalize}, but word order, titles and connectors are kept and
     * each word starts with a capital, so an analyst can read it. Unvowelled Arabic gives
     * unvowelled Latin ("محمد" → "Mhmd"); see KNOWN_LIMITATIONS. Latin input comes back with
     * accents removed and spaces tidied.
     */
    public String latin(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return "";
        }
        String text = toAscii(rawName).replace("\u02bf", "a");
        text = APOSTROPHES.matcher(text).replaceAll("");
        text = SPACES.matcher(text).replaceAll(" ").strip();
        var out = new StringBuilder();
        for (String word : text.split(" ")) {
            if (word.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }

    /**
     * NFKC, the Arabic preparation and the transliteration. All three leave plain ASCII text as it
     * is, so ASCII names (most payments) skip them (NameNormalizerProperties checks this).
     */
    static String toAscii(String rawName) {
        if (isAscii(rawName)) {
            return rawName;
        }
        String text = Normalizer.normalize(rawName, Normalizer.Form.NFKC);
        text = prepareArabic(text);
        return transliterator().transliterate(text);
    }

    /** The full path, also for ASCII text; only for the property test. */
    static String toAsciiAlways(String rawName) {
        return transliterator().transliterate(prepareArabic(Normalizer.normalize(rawName, Normalizer.Form.NFKC)));
    }

    private static Transliterator transliterator() {
        return TO_ASCII[(int) (Thread.currentThread().threadId() % TO_ASCII.length)];
    }

    private static boolean isAscii(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) >= 0x80) {
                return false;
            }
        }
        return true;
    }

    private static String prepareArabic(String text) {
        String t = ARABIC_ARTICLE.matcher(text).replaceAll("ال ");
        return t.replace("ة", "").replace("ـ", "");
    }

    private static void addToken(String word, Set<String> out) {
        String lower = word.toLowerCase(Locale.ROOT);
        if (TITLES.contains(lower)) {
            return;
        }
        String connector = CONNECTORS.get(lower);
        if (connector != null) {
            out.add(connector);
            return;
        }
        Matcher abd = ABD_PREFIX.matcher(lower);
        if (abd.matches()) {
            out.add(NormalizedName.ABD);
            addToken(abd.group(1), out);
            return;
        }
        out.add(lower);
    }
}
