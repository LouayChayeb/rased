package com.rased.monitoring.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.monitoring.domain.RuleSet;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class YamlRuleSetTest {

    @Test
    void rulesV1_isReadWithItsVersion() { // AC-US-18.4
        RuleSet rules = YamlRuleSet.load("rules-v1");

        assertThat(rules.version()).isEqualTo("rules-v1");
        assertThat(rules.structuring().reportingLimit()).isEqualByComparingTo("5000");
        assertThat(rules.structuring().window()).isEqualTo(Duration.ofMinutes(60));
        assertThat(rules.velocity().maxCount()).isEqualTo(10);
        assertThat(rules.highRiskCountry().countries()).contains("KP", "IR", "MM");
    }

    @Test
    void onlyRuleFileNamesAreAccepted() {
        assertThatThrownBy(() -> YamlRuleSet.load("../application")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> YamlRuleSet.load("rules-v999"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void aMissingSetting_isNamed() {
        String yaml = """
                version: rules-v1
                velocity: {count-window: PT60M, max-count: 10, amount-window: PT24H, max-amount: 1, currency: TND}
                new-high-risk-country: {countries: [IR]}
                """;
        assertThatThrownBy(() ->
                        YamlRuleSet.parse(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), "test.yaml"))
                .hasMessage("missing 'structuring' in test.yaml");
    }
}
