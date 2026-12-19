package com.rased.screening.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.screening.domain.Matcher;
import com.rased.screening.domain.ScoringRules;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class YamlScoringRulesTest {

    @Test
    void theShippedFile_loads() {
        ScoringRules rules = YamlScoringRules.fromClasspath();

        assertThat(rules.version()).startsWith("thresholds-v");
        assertThat(rules.weight(Matcher.JARO_WINKLER)
                        + rules.weight(Matcher.PHONETIC)
                        + rules.weight(Matcher.TOKEN_SET))
                .isEqualTo(1.0);
        assertThat(rules.matchThreshold()).isBetween(0.5, 1.0);
    }

    @Test
    void missingKey_isReportedByName() {
        String yaml = "version: v\nweights: {token-set: 0, jaro-winkler: 0.5, phonetic: 0.5}\nmatch-threshold: 0.6\n";

        assertThatThrownBy(
                        () -> YamlScoringRules.parse(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8))))
                .hasMessageContaining("secondary-checks");
    }

    @Test
    void theShippedCommonWords_load_withSpellings() {
        ScoringRules rules = YamlScoringRules.fromClasspath();

        assertThat(rules.commonWordPenalty()).isPositive();
        assertThat(rules.commonWords().contains("mohamed")).isTrue();
        assertThat(rules.commonWords().contains("ali")).isTrue();
        assertThat(rules.commonWords().contains("brahim"))
                .as("a spelling of ibrahim")
                .isTrue();
        assertThat(rules.commonWords().contains("trabelsi")).isFalse();
        assertThat(rules.commonWords().contains("hamdi"))
                .as("a family name, not ahmed")
                .isFalse();
    }

    @Test
    void commonWordsFile_withoutCounts_isRejected() {
        assertThat(YamlScoringRules.commonWordCounts("screening/common-words.txt"))
                .containsEntry("ali", 425)
                .hasSizeGreaterThan(100);
        assertThatThrownBy(() -> YamlScoringRules.commonWordCounts("screening/missing.txt"))
                .hasMessageContaining("not found");
    }
}
