package com.rased.screening.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.rased.shared.name.NameNormalizer;
import org.junit.jupiter.api.Test;

class NameMatchScorerTest {

    private final NameNormalizer normalizer = new NameNormalizer();
    private final NameMatchScorer scorer = new NameMatchScorer();

    private double score(String a, String b) {
        return scorer.score(normalizer.normalize(a), normalizer.normalize(b));
    }

    @Test
    void sameName_scoresOne() {
        assertThat(score("Mohamed Ben Ali", "BEN ALI, Mohamed")).isEqualTo(1.0, within(1e-9));
    }

    @Test
    void arabicAndLatinSpellings_scoreHigh() { // AC-US-08.1
        assertThat(score("محمد بن علي", "Muhammad bin Aly")).isGreaterThan(0.8);
    }

    @Test
    void keyCollision_isPulledDownByJaroWinkler() {
        double sameSpelling = score("Mohamed Trabelsi", "Mohammed Trabelsi");
        double differentName = score("Mohamed Trabelsi", "Mahmoud Trabelsi");

        assertThat(differentName).isLessThan(sameSpelling);
    }

    @Test
    void unrelatedNames_scoreLow() {
        assertThat(score("Youssef Gharbi", "Karim Mansour")).isLessThan(0.5);
    }

    @Test
    void emptyName_scoresZero() {
        assertThat(score("", "Ali")).isZero();
        assertThat(score("Dr.", "Ali")).isZero();
    }

    @Test
    void scoreIsSymmetric() {
        assertThat(score("Abdelkader Hamdi", "Abd el Kader Al-Hamdi"))
                .isEqualTo(score("Abd el Kader Al-Hamdi", "Abdelkader Hamdi"));
    }
}
