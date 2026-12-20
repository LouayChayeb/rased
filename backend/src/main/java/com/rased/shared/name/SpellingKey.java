package com.rased.shared.name;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reduces one Latin name token to a key that most spellings of the same Arabic name share.
 *
 * <p>Why: Arabic does not write short vowels, so "محمد" is transliterated "mhmd" while people
 * write "Mohamed", "Muhammad" or "Mohammed". Keeping only the consonant skeleton makes these
 * equal. The rules, in order:
 *
 * <ol>
 *   <li>Common two-letter sounds become one letter: dh→d, th→t, kh→k, gh→g, sh/ch→s, ph→f, dj→j,
 *       ou→u.
 *   <li>Close sounds merge: q→k, c→k, z→s, x→ks.
 *   <li>Vowels and the half-vowels w and y are dropped (they are what spellings disagree on).
 *   <li>Doubled letters collapse: "mhmmd" → "mhmd".
 * </ol>
 *
 * <p>This trades some precision for recall: "Ahmed" and "Hamid" share the key "hmd". The match
 * scorer combines it with other matchers, and the labelled set measures the effect.
 */
public final class SpellingKey {

    private SpellingKey() {}

    /**
     * Key for one lowercase ASCII token. Returns an empty string when nothing is left (for
     * example "ali" → "l" but "aya" → "").
     */
    public static String of(String token) {
        String known = KNOWN.get(token);
        if (known != null) {
            return known;
        }
        String key = compute(token);
        if (KNOWN.size() >= MAX_KNOWN) {
            KNOWN.clear();
        }
        KNOWN.put(token, key);
        return key;
    }

    /**
     * Keys already computed. Names repeat a lot (the scorer asks for the key of the same list words
     * for every payment), and computing one makes up to 13 string copies: in the load test these
     * copies were about 15% of the backend's CPU. Cleared when it reaches {@link #MAX_KNOWN} words.
     */
    private static final Map<String, String> KNOWN = new ConcurrentHashMap<>();

    static final int MAX_KNOWN = 200_000;

    static String compute(String token) {
        String s = token.toLowerCase(Locale.ROOT);
        s = s.replace("dh", "d")
                .replace("th", "t")
                .replace("kh", "k")
                .replace("gh", "g")
                .replace("sh", "s")
                .replace("ch", "s")
                .replace("ph", "f")
                .replace("dj", "j")
                .replace("ou", "u");
        s = s.replace('q', 'k').replace('c', 'k').replace('z', 's').replace("x", "ks");
        return withoutVowelsAndRepeats(s);
    }

    /**
     * Drops a, e, i, o, u, w, y, then collapses repeated letters ("mhhmd" → "mhmd"), in one pass.
     * It was a regular expression, compiled again on every call; the scorer asks for keys
     * thousands of times a second.
     */
    private static String withoutVowelsAndRepeats(String s) {
        var out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u' || c == 'w' || c == 'y') {
                continue;
            }
            if (out.isEmpty() || out.charAt(out.length() - 1) != c) {
                out.append(c);
            }
        }
        return out.toString();
    }
}
