package com.rased.monitoring.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Edges of the small value types, found by the mutation run (NFR-MAINT-02). */
class SmallValuesTest {

    @ParameterizedTest
    @CsvSource({
        "PT60M, 60 minutes",
        "PT119M, 119 minutes",
        "PT120M, 2 hours",
        "PT150M, 150 minutes",
        "PT24H, 24 hours",
        "PT47H, 47 hours",
        "PT48H, 2 days",
        "PT49H, 49 hours",
        "P7D, 7 days"
    })
    void windows_areWrittenTheWayAnAnalystReadsThem(Duration window, String expected) {
        assertThat(Windows.describe(window)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.5", "1"})
    void anomalyScore_acceptsZeroToOne(String score) {
        assertThat(new AnomalyScore(new BigDecimal(score), List.of(), "m").score())
                .isEqualByComparingTo(score);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.0001", "1.0001"})
    void anomalyScore_refusesOutsideZeroToOne(String score) {
        assertThatThrownBy(() -> new AnomalyScore(new BigDecimal(score), List.of(), "m"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
