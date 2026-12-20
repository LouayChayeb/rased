package com.rased.screening.adapter.out;

import com.rased.screening.domain.CommonWords;
import com.rased.screening.domain.Matcher;
import com.rased.screening.domain.ScoringRules;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Reads {@link ScoringRules} from {@code screening/thresholds.yaml} on the classpath. */
public final class YamlScoringRules {

    public static final String RESOURCE = "/screening/thresholds.yaml";

    private YamlScoringRules() {}

    public static ScoringRules fromClasspath() {
        try (InputStream in = YamlScoringRules.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(RESOURCE + " not found on the classpath");
            }
            return parse(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static ScoringRules parse(InputStream in) {
        Map<String, Object> root = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
        Map<String, Object> weights = map(root, "weights");
        Map<String, Object> checks = map(root, "secondary-checks");
        var w = new EnumMap<Matcher, Double>(Matcher.class);
        w.put(Matcher.TOKEN_SET, number(weights, "token-set"));
        w.put(Matcher.JARO_WINKLER, number(weights, "jaro-winkler"));
        w.put(Matcher.PHONETIC, number(weights, "phonetic"));
        return new ScoringRules(
                (String) required(root, "version"),
                w,
                number(root, "match-threshold"),
                (int) number(checks, "birth-year-tolerance"),
                number(checks, "birth-year-penalty"),
                number(checks, "nationality-penalty"),
                checks.containsKey("partial-name-penalty") ? number(checks, "partial-name-penalty") : 0.0,
                checks.containsKey("common-word-penalty") ? number(checks, "common-word-penalty") : 0.0,
                checks.containsKey("common-words")
                        ? CommonWords.from(
                                commonWordCounts((String) checks.get("common-words")),
                                (int) number(checks, "common-word-min-entries"),
                                number(checks, "common-word-similarity"))
                        : CommonWords.NONE);
    }

    /**
     * Reads a common-words file from the classpath: one {@code word entries} per line, where
     * entries is the number of list entries that contain the word; {@code #} starts a comment.
     */
    static Map<String, Integer> commonWordCounts(String resource) {
        String path = resource.startsWith("/") ? resource : "/" + resource;
        try (InputStream in = YamlScoringRules.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException(path + " not found on the classpath");
            }
            var words = new HashMap<String, Integer>();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                String trimmed = line.strip();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                String[] parts = trimmed.split("\\s+");
                if (parts.length != 2) {
                    throw new IllegalStateException(path + ": expected 'word entries', got '" + trimmed + "'");
                }
                words.put(parts[0], Integer.parseInt(parts[1]));
            }
            if (words.isEmpty()) {
                throw new IllegalStateException(path + " has no words");
            }
            return words;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Map<String, Object> parent, String key) {
        return (Map<String, Object>) required(parent, key);
    }

    private static double number(Map<String, Object> parent, String key) {
        return ((Number) required(parent, key)).doubleValue();
    }

    private static Object required(Map<String, Object> parent, String key) {
        Object value = parent.get(key);
        if (value == null) {
            throw new IllegalStateException("missing '" + key + "' in " + RESOURCE);
        }
        return value;
    }
}
