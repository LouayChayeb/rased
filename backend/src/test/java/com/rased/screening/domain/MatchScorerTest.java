package com.rased.screening.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.rased.shared.ListVersionId;
import com.rased.shared.name.NameNormalizer;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MatchScorerTest {

    static final ScoringRules RULES = new ScoringRules(
            "test",
            Map.of(Matcher.TOKEN_SET, 0.0, Matcher.JARO_WINKLER, 0.6, Matcher.PHONETIC, 0.4),
            0.66,
            1,
            0.15,
            0.05);

    private final NameNormalizer normalizer = new NameNormalizer();
    private final MatchScorer scorer = new MatchScorer(RULES);

    private double nameScore(String a, String b) {
        return scorer.nameScore(normalizer.normalize(a), normalizer.normalize(b));
    }

    private Party party(String name, Integer birthYear, String nationality) {
        return new Party(normalizer.normalize(name), Optional.ofNullable(birthYear), Optional.ofNullable(nationality));
    }

    private Candidate candidate(Integer birthYear, Set<String> nationalities, String... names) {
        return new Candidate(
                new ListVersionId("OFAC_SDN", 1),
                "SDN-1",
                List.of(names).stream().map(normalizer::normalize).toList(),
                Optional.ofNullable(birthYear),
                nationalities);
    }

    @Test
    void sameTokensInAnyOrder_isAnExactAlias_andScoresOne() {
        assertThat(nameScore("Mohamed Ben Ali", "BEN ALI, Mohamed")).isEqualTo(1.0);
    }

    @Test
    void arabicAndLatinSpellings_scoreHigh() { // AC-US-08.1
        assertThat(nameScore("محمد بن علي", "Muhammad bin Aly")).isGreaterThan(0.8);
    }

    @Test
    void keyCollision_isPulledDownByJaroWinkler() {
        assertThat(nameScore("Mohamed Trabelsi", "Mahmoud Trabelsi"))
                .isLessThan(nameScore("Mohamed Trabelsi", "Mohammed Trabelsi"));
    }

    @Test
    void unrelatedNames_scoreLow() {
        assertThat(nameScore("Youssef Gharbi", "Karim Mansour")).isLessThan(0.5);
    }

    @Test
    void emptyName_scoresZero() {
        assertThat(nameScore("", "Ali")).isZero();
        assertThat(nameScore("Dr.", "Ali")).isZero();
    }

    @Test
    void everyMatcherScore_isStored() { // AC-US-09.1
        NameHit hit =
                scorer.score(party("Mohammed Trabelsi", null, null), candidate(null, Set.of(), "Mohamed Trabelsi"));

        assertThat(hit.matcherScores()).containsOnlyKeys(Matcher.values());
        assertThat(hit.matcherScores().get(Matcher.EXACT_ALIAS)).isEqualByComparingTo("0");
        assertThat(hit.matcherScores().get(Matcher.TOKEN_SET)).isEqualByComparingTo("0.5");
        assertThat(hit.matcherScores().get(Matcher.PHONETIC)).isEqualByComparingTo("1");
        assertThat(hit.matchedTokens()).containsExactlyInAnyOrder("mohammed", "trabelsi");
        assertThat(hit.matchedName()).isEqualTo("mohamed trabelsi");
        assertThat(hit.finalScore()).isEqualTo(hit.nameScore());
        assertThat(hit.finalScore().scale()).isEqualTo(4);
        assertThat(hit.hit()).isTrue();
    }

    @Test
    void bestAliasOfTheCandidate_isKept() {
        NameHit hit = scorer.score(
                party("Abu Bakr Haddad", null, null),
                candidate(null, Set.of(), "Karim Mansour", "Abou Bakr Al-Haddad"));

        assertThat(hit.matchedName()).contains("abou", "bakr", "haddad");
        assertThat(hit.hit()).isTrue();
    }

    @Test
    void birthYearTwentyYearsApart_lowersTheScore() { // AC-US-09.2
        Candidate listed = candidate(1971, Set.of(), "Mohamed Ben Ali");

        NameHit sameYear = scorer.score(party("Mohamed Ben Ali", 1971, null), listed);
        NameHit farApart = scorer.score(party("Mohamed Ben Ali", 1991, null), listed);

        assertThat(farApart.finalScore()).isLessThan(sameYear.finalScore());
        assertThat(farApart.finalScore()).isEqualByComparingTo("0.85");
        assertThat(farApart.adjustments()).singleElement().satisfies(a -> {
            assertThat(a.kind()).isEqualTo(Adjustment.Kind.BIRTH_YEAR_DIFFERS);
            assertThat(a.delta()).isEqualByComparingTo("-0.15");
            assertThat(a.detail()).isEqualTo("birth years differ by 20");
        });
    }

    @Test
    void birthYearWithinTolerance_orMissing_changesNothing() {
        Candidate listed = candidate(1971, Set.of(), "Mohamed Ben Ali");

        assertThat(scorer.score(party("Mohamed Ben Ali", 1972, null), listed).adjustments())
                .isEmpty();
        assertThat(scorer.score(party("Mohamed Ben Ali", null, null), listed).adjustments())
                .isEmpty();
        assertThat(scorer.score(party("Mohamed Ben Ali", 1991, null), candidate(null, Set.of(), "Mohamed Ben Ali"))
                        .adjustments())
                .isEmpty();
    }

    @Test
    void differentNationality_lowersTheScore_sharedOrUnknownDoesNot() {
        Candidate listed = candidate(null, Set.of("TN", "LY"), "Mohamed Ben Ali");

        assertThat(scorer.score(party("Mohamed Ben Ali", null, "FR"), listed).finalScore())
                .isEqualByComparingTo("0.95");
        assertThat(scorer.score(party("Mohamed Ben Ali", null, "LY"), listed).adjustments())
                .isEmpty();
        assertThat(scorer.score(party("Mohamed Ben Ali", null, null), listed).adjustments())
                .isEmpty();
    }

    @Test
    void adjustments_neverPushTheScoreBelowZero() {
        var harsh = new ScoringRules("harsh", RULES.weights(), 0.66, 0, 1.0, 1.0);
        NameHit hit = new MatchScorer(harsh)
                .score(party("Karim Mansour", 1950, "FR"), candidate(2000, Set.of("TN"), "Youssef Gharbi"));

        assertThat(hit.finalScore()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(hit.hit()).isFalse();
    }

    @Test
    void scoreAtTheThreshold_isAHit() {
        var rules = new ScoringRules("t", RULES.weights(), 0.85, 1, 0.15, 0.05);
        NameHit hit = new MatchScorer(rules)
                .score(party("Mohamed Ben Ali", 1991, null), candidate(1971, Set.of(), "Mohamed Ben Ali"));

        assertThat(hit.finalScore()).isEqualByComparingTo("0.85");
        assertThat(hit.hit()).isTrue();
    }

    @Test
    void rules_areValidated() {
        assertThatThrownBy(() -> new ScoringRules("x", Map.of(Matcher.PHONETIC, 0.5), 0.6, 1, 0.1, 0.1))
                .hasMessageContaining("add up to 1");
        assertThatThrownBy(() -> new ScoringRules("x", Map.of(Matcher.EXACT_ALIAS, 1.0), 0.6, 1, 0.1, 0.1))
                .hasMessageContaining("EXACT_ALIAS");
        assertThatThrownBy(() -> new ScoringRules("x", Map.of(Matcher.PHONETIC, 1.0), 1.2, 1, 0.1, 0.1))
                .hasMessageContaining("matchThreshold");
    }

    @Test
    void nameScore_isSymmetric() {
        assertThat(nameScore("Abdelkader Hamdi", "Abd el Kader Al-Hamdi"))
                .isEqualTo(nameScore("Abd el Kader Al-Hamdi", "Abdelkader Hamdi"), within(1e-12));
    }

    // ---- partial names (thresholds-v3) ----

    private static final ScoringRules PARTIAL_RULES =
            new ScoringRules("partial", RULES.weights(), 0.66, 1, 0.15, 0.05, 0.35);

    private boolean partial(String a, String b) {
        return MatchScorer.isPartial(normalizer.normalize(a), normalizer.normalize(b));
    }

    @Test
    void oneSharedFirstName_isPartial() {
        assertThat(partial("bilal", "Bilel Haddad")).isTrue();
        assertThat(partial("Leila Gharbi", "karimi leila")).isTrue();
    }

    @Test
    void oneSharedCompanyWord_isPartial() {
        assertThat(partial("Atlas Export SARL", "atlas")).isTrue();
    }

    @Test
    void leftOutMiddleNames_orOtherOrder_areNotPartial() {
        assertThat(partial("Mohamed Trabelsi", "Mohamed Ben Ali Trabelsi")).isFalse();
        assertThat(partial("Mohamed Ben Ali", "BEN ALI, Mohamed")).isFalse();
        assertThat(partial("Atlas Export SARL", "Atlas Export")).isFalse();
    }

    @Test
    void twoSingleWords_areNotPartial() {
        assertThat(partial("Bilal", "Bilel")).isFalse();
    }

    @Test
    void partialName_isPenalised_andNoLongerAHit() {
        var partialScorer = new MatchScorer(PARTIAL_RULES);
        NameHit hit = partialScorer.score(party("bilal", null, null), candidate(null, Set.of(), "Bilel Haddad"));

        assertThat(hit.adjustments()).anySatisfy(a -> {
            assertThat(a.kind()).isEqualTo(Adjustment.Kind.PARTIAL_NAME);
            assertThat(a.delta()).isEqualByComparingTo("-0.35");
        });
        assertThat(hit.hit()).isFalse();
    }

    @Test
    void penaltyOff_keepsTheOldScore() {
        NameHit hit = scorer.score(party("bilal", null, null), candidate(null, Set.of(), "Bilel Haddad"));

        assertThat(hit.adjustments()).noneMatch(a -> a.kind() == Adjustment.Kind.PARTIAL_NAME);
    }

    @Test
    void fullAlias_beatsAOneWordAlias_afterThePenalty() {
        var partialScorer = new MatchScorer(PARTIAL_RULES);
        NameHit hit = partialScorer.score(
                party("Mohamed Ben Ali", null, null), candidate(null, Set.of(), "Mohamed", "Mohamed Ben Aly"));

        assertThat(hit.adjustments()).noneMatch(a -> a.kind() == Adjustment.Kind.PARTIAL_NAME);
        assertThat(hit.hit()).isTrue();
    }

    @Test
    void partialPenalty_isValidated() {
        assertThatThrownBy(() -> new ScoringRules("x", RULES.weights(), 0.6, 1, 0.1, 0.1, 1.5))
                .hasMessageContaining("partialNamePenalty");
    }

    private static final CommonWords COMMON =
            CommonWords.of(Set.of("mohamed", "muhammad", "ahmed", "ali", "aly", "hassan", "omar"));

    private static final ScoringRules COMMON_RULES =
            new ScoringRules("common", RULES.weights(), 0.66, 1, 0.15, 0.05, 0.35, 0.35, COMMON);

    private boolean onlyCommon(String a, String b) {
        return MatchScorer.onlyCommonWordsShared(normalizer.normalize(a), normalizer.normalize(b), COMMON);
    }

    @Test
    void sharingOnlyCommonWords_whileTheNamesDiffer_isCommonOnly() {
        assertThat(onlyCommon("Ahmed Ben Ali", "Ahmed Ali Iman")).isTrue();
        assertThat(onlyCommon("Mohamed Ali Trabelsi", "Muhammad Aly Gharbi")).isTrue();
    }

    @Test
    void aSharedDistinctiveWord_isNotCommonOnly() {
        assertThat(onlyCommon("Mohamed Trabelsi", "Chabaane Ben Mohamed Trabelsi"))
                .isFalse();
        assertThat(onlyCommon("Ahmed Saidi", "Ahmad Saidi")).isFalse();
    }

    @Test
    void sameWordsInAnyOrderOrSpelling_isNeverCommonOnly() {
        // That is the listed name itself: birth year and nationality decide the rest.
        assertThat(onlyCommon("Omar Hassan", "Hassan Omar")).isFalse();
        assertThat(onlyCommon("Mohamed Ali", "Muhammad Aly")).isFalse();
    }

    @Test
    void noSharedWord_orNoCommonWords_isNotCommonOnly() {
        assertThat(onlyCommon("Karim Haddad", "Walid Jlassi")).isFalse();
        assertThat(MatchScorer.onlyCommonWordsShared(
                        normalizer.normalize("Ahmed Ali"), normalizer.normalize("Ahmed Ali Iman"), CommonWords.NONE))
                .isFalse();
    }

    @Test
    void commonWordsOnly_isPenalised_andExplained() {
        var commonScorer = new MatchScorer(COMMON_RULES);
        NameHit hit =
                commonScorer.score(party("Ahmed Ben Ali", null, null), candidate(null, Set.of(), "Ahmed Ali Iman"));

        assertThat(hit.adjustments()).singleElement().satisfies(a -> {
            assertThat(a.kind()).isEqualTo(Adjustment.Kind.COMMON_WORDS_ONLY);
            assertThat(a.delta()).isEqualByComparingTo("-0.35");
            assertThat(a.detail()).contains("ahmed", "ali");
        });
        assertThat(hit.hit()).isFalse();
        assertThat(new MatchScorer(PARTIAL_RULES)
                        .score(party("Ahmed Ben Ali", null, null), candidate(null, Set.of(), "Ahmed Ali Iman"))
                        .hit())
                .as("without the rule it was a hit")
                .isTrue();
    }

    @Test
    void partialAndCommonOnly_doNotAddUp() {
        var commonScorer = new MatchScorer(COMMON_RULES);
        NameHit hit = commonScorer.score(party("Ali", null, null), candidate(null, Set.of(), "Ali Haddad"));

        assertThat(hit.adjustments()).hasSize(1);
        assertThat(hit.adjustments().get(0).delta()).isEqualByComparingTo("-0.35");
    }

    @Test
    void commonWordPenalty_isValidated() {
        assertThatThrownBy(() -> new ScoringRules("x", RULES.weights(), 0.6, 1, 0.1, 0.1, 0.35, 2.0, COMMON))
                .hasMessageContaining("commonWordPenalty");
    }
}
