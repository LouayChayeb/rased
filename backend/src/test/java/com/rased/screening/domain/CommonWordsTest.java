package com.rased.screening.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;

class CommonWordsTest {

    private static final Map<String, Integer> COUNTS =
            Map.of("ibrahim", 155, "mohamed", 201, "hamid", 70, "trabelsi", 3);

    @Test
    void wordsFoundInEnoughEntries_areCommon() {
        var common = CommonWords.from(COUNTS, 80, 0.88);

        assertThat(common.contains("ibrahim")).isTrue();
        assertThat(common.contains("mohamed")).isTrue();
        assertThat(common.contains("hamid")).as("70 entries, below 80").isFalse();
        assertThat(common.contains("trabelsi")).isFalse();
        assertThat(common.size()).isEqualTo(2);
    }

    @Test
    void closeSpellings_ofACommonWord_areCommon() {
        var common = CommonWords.from(COUNTS, 80, 0.88);

        assertThat(common.contains("brahim")).isTrue();
        assertThat(common.contains("mohamad")).isTrue();
        assertThat(common.contains("hamdi")).isFalse();
        assertThat(common.contains("brahim"))
                .as("the remembered answer is the same")
                .isTrue();
    }

    @Test
    void none_containsNothing() {
        assertThat(CommonWords.NONE.contains("mohamed")).isFalse();
        assertThat(CommonWords.NONE.isEmpty()).isTrue();
    }

    @Test
    void badSettings_areRejected() {
        assertThatThrownBy(() -> CommonWords.from(COUNTS, 0, 0.88)).hasMessageContaining("minEntries");
        assertThatThrownBy(() -> CommonWords.from(COUNTS, 80, 0)).hasMessageContaining("similarity");
    }
}
