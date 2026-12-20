package com.rased.screening.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.commons.text.similarity.JaroWinklerSimilarity;

/**
 * Name words that appear in many list entries, such as "mohamed", "ali" or "ibrahim"
 * (thresholds-v4, rare-word evidence). Sharing them says little about who someone is.
 *
 * <p>A word is common when the lists contain it in at least {@code minEntries} entries, or when it
 * is a close spelling of such a word (Jaro-Winkler {@code similarity} or more). People spell these
 * names many ways: "Brahim" and "Ebrahim" are rare in the lists, but they are "Ibrahim", which is
 * not. Spelling keys are not used for this: "Hamdi" (a family name) has the key of "Ahmed".
 *
 * <p>Answers for words outside the list are remembered, up to {@link #MAX_REMEMBERED} words.
 */
public final class CommonWords {

    /** How many looked-up words are remembered before the memory is cleared. */
    static final int MAX_REMEMBERED = 100_000;

    private static final JaroWinklerSimilarity JARO_WINKLER = new JaroWinklerSimilarity();

    /** No common words: the check is off. */
    public static final CommonWords NONE = new CommonWords(Set.of(), 0, 1.0);

    private final Set<String> words;
    private final List<String> wordList;
    private final int minEntries;
    private final double similarity;
    private final Map<String, Boolean> remembered = new ConcurrentHashMap<>();

    private CommonWords(Set<String> words, int minEntries, double similarity) {
        this.words = Set.copyOf(words);
        this.wordList = List.copyOf(words);
        this.minEntries = minEntries;
        this.similarity = similarity;
    }

    /**
     * @param entriesWith for each normalised word, the number of list entries that contain it
     * @param minEntries a word found in at least this many entries is common
     * @param similarity a word this close (Jaro-Winkler) to a common word is common too
     */
    public static CommonWords from(Map<String, Integer> entriesWith, int minEntries, double similarity) {
        Objects.requireNonNull(entriesWith, "entriesWith");
        if (minEntries < 1) {
            throw new IllegalArgumentException("minEntries must be >= 1, got " + minEntries);
        }
        if (similarity <= 0 || similarity > 1) {
            throw new IllegalArgumentException("similarity must be in (0, 1], got " + similarity);
        }
        var words = new HashSet<String>();
        entriesWith.forEach((word, count) -> {
            if (count >= minEntries) {
                words.add(word);
            }
        });
        return new CommonWords(words, minEntries, similarity);
    }

    /** Only these exact words, no spellings (tests). */
    public static CommonWords of(Set<String> words) {
        return new CommonWords(words, 1, 1.0);
    }

    public boolean contains(String word) {
        if (words.contains(word)) {
            return true;
        }
        if (similarity >= 1.0 || wordList.isEmpty()) {
            return false;
        }
        Boolean known = remembered.get(word);
        if (known != null) {
            return known;
        }
        boolean close = false;
        for (String w : wordList) {
            if (JARO_WINKLER.apply(word, w) >= similarity) {
                close = true;
                break;
            }
        }
        if (remembered.size() >= MAX_REMEMBERED) {
            remembered.clear();
        }
        remembered.put(word, close);
        return close;
    }

    public boolean isEmpty() {
        return words.isEmpty();
    }

    public int size() {
        return words.size();
    }

    public int minEntries() {
        return minEntries;
    }

    public double similarity() {
        return similarity;
    }

    @Override
    public String toString() {
        return "CommonWords[" + words.size() + " words, min " + minEntries + " entries, similarity " + similarity + "]";
    }
}
