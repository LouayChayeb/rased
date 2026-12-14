package com.rased.monitoring.adapter.out;

import com.rased.monitoring.domain.NewHighRiskCountryRule;
import com.rased.monitoring.domain.RuleSet;
import com.rased.monitoring.domain.StructuringRule;
import com.rased.monitoring.domain.VelocityRule;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * Reads a {@link RuleSet} from {@code monitoring/<version>.yaml} on the classpath. Every released
 * version stays in the jar, so replay can load the one a past decision used.
 */
public final class YamlRuleSet {

    private static final Pattern VERSION = Pattern.compile("rules-v\\d+");

    private YamlRuleSet() {}

    public static RuleSet load(String version) {
        if (!VERSION.matcher(version).matches()) {
            throw new IllegalArgumentException("rule version must look like rules-v1, got " + version);
        }
        String resource = "/monitoring/" + version + ".yaml";
        try (InputStream in = YamlRuleSet.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException(resource + " not found on the classpath");
            }
            RuleSet rules = parse(in, resource);
            if (!rules.version().equals(version)) {
                throw new IllegalStateException(resource + " says it is " + rules.version());
            }
            return rules;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static RuleSet parse(InputStream in, String resource) {
        Map<String, Object> root = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
        var file = new Section(root, resource);
        Section v = file.section("velocity");
        Section s = file.section("structuring");
        Section c = file.section("new-high-risk-country");
        return new RuleSet(
                file.text("version"),
                new VelocityRule(
                        v.duration("count-window"),
                        v.integer("max-count"),
                        v.duration("amount-window"),
                        v.decimal("max-amount"),
                        v.text("currency")),
                new StructuringRule(
                        s.decimal("reporting-limit"),
                        s.decimal("band-from"),
                        s.text("currency"),
                        s.duration("window"),
                        s.integer("min-count")),
                new NewHighRiskCountryRule(new HashSet<>(c.texts("countries"))));
    }

    private record Section(Map<String, Object> values, String resource) {

        @SuppressWarnings("unchecked")
        Section section(String key) {
            return new Section((Map<String, Object>) required(key), resource);
        }

        String text(String key) {
            return required(key).toString();
        }

        int integer(String key) {
            return ((Number) required(key)).intValue();
        }

        BigDecimal decimal(String key) {
            return new BigDecimal(required(key).toString());
        }

        Duration duration(String key) {
            return Duration.parse(text(key));
        }

        List<String> texts(String key) {
            return ((List<?>) required(key)).stream().map(Object::toString).toList();
        }

        private Object required(String key) {
            Object value = values.get(key);
            if (value == null) {
                throw new IllegalStateException("missing '" + key + "' in " + resource);
            }
            return value;
        }
    }
}
