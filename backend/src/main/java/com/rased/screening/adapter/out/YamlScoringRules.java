package com.rased.screening.adapter.out;

import com.rased.screening.domain.Matcher;
import com.rased.screening.domain.ScoringRules;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.EnumMap;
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
                checks.containsKey("partial-name-penalty") ? number(checks, "partial-name-penalty") : 0.0);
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
