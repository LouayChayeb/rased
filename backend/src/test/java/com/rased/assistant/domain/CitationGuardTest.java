package com.rased.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** TC-21: every claim cites a source, else "I don't know". */
class CitationGuardTest {

    private static final List<Citation> SOURCES = List.of(
            new Citation(1, Citation.Kind.PAYMENT, "payment/x", Optional.empty()),
            new Citation(2, Citation.Kind.EVIDENCE, "case/x#decision", Optional.empty()),
            new Citation(3, Citation.Kind.POLICY, "corpus/screening-policy.md#4.2", Optional.of("8c78")));

    @Test
    void aSentenceGivingAHoldReasonTheCaseDoesNotHaveIsRemoved() {
        var answer = CitationGuard.check(
                "The payment was held because VELOCITY fired [2]. It was also held for SCREENING_UNAVAILABLE [3]."
                        + " SCREENING_UNAVAILABLE says nothing about the customer [3].",
                SOURCES,
                java.util.Set.of("VELOCITY"));

        assertThat(answer.text())
                .isEqualTo("The payment was held because VELOCITY fired [2]. SCREENING_UNAVAILABLE says nothing"
                        + " about the customer [3].");
        assertThat(answer.droppedSentences()).isEqualTo(1);
    }

    @Test
    void aFullyCitedAnswerIsKeptWithTheSourcesItUses() {
        var answer = CitationGuard.check(
                "The creditor matched an OFAC entry with score 0.9340 [2]. Policy holds at 0.66 or above [3].",
                SOURCES);

        assertThat(answer.dontKnow()).isFalse();
        assertThat(answer.text())
                .isEqualTo(
                        "The creditor matched an OFAC entry with score 0.9340 [2]. Policy holds at 0.66 or above [3].");
        assertThat(answer.citations()).extracting(Citation::id).containsExactly(2, 3);
        assertThat(answer.droppedSentences()).isZero();
    }

    @Test
    void uncitedSentencesAreRemoved() {
        var answer = CitationGuard.check(
                "Here is what I found. The score was 0.9340 [2]. This customer is probably a terrorist!", SOURCES);

        assertThat(answer.text()).isEqualTo("The score was 0.9340 [2].");
        assertThat(answer.droppedSentences()).isEqualTo(2);
    }

    @Test
    void aSourceNumberThatWasNeverGivenDoesNotCount() {
        assertThat(CitationGuard.check("FATF says block it [7].", SOURCES).dontKnow())
                .isTrue();

        var mixed = CitationGuard.check("It was held [2, 7]. Also [9] held.", SOURCES);
        assertThat(mixed.text()).isEqualTo("It was held [2].");
        assertThat(mixed.citations()).extracting(Citation::id).containsExactly(2);
    }

    @Test
    void marksAfterTheFullStopAndListsOfMarksCount() {
        var answer = CitationGuard.check("Held for a name match. [2][3] The reference is unusual. [1]", SOURCES);

        assertThat(answer.text()).isEqualTo("Held for a name match. [2][3] The reference is unusual. [1]");
        assertThat(answer.citations()).hasSize(3);
    }

    @Test
    void nothingCitedOrTheModelNotKnowingGivesTheExactSentence() {
        assertThat(CitationGuard.check("It looks fine to me.", SOURCES).text()).isEqualTo(AssistantAnswer.I_DONT_KNOW);
        assertThat(CitationGuard.check("I don't know based on the available sources.", SOURCES)
                        .dontKnow())
                .isTrue();
        assertThat(CitationGuard.check("  ", SOURCES).citations()).isEmpty();
    }

    @Test
    void reportHeadingsAreKept() {
        var answer = CitationGuard.check(
                "## Summary\nA payment of 4900.000 TND was held [1][2].\n\n## Grounds for suspicion\nNo source here.",
                SOURCES);

        assertThat(answer.text())
                .isEqualTo("## Summary\nA payment of 4900.000 TND was held [1][2].\n## Grounds for suspicion");
    }

    @Test
    void decimalsDoNotEndASentence() {
        assertThat(CitationGuard.sentences("Score 0.9340 is above 0.66 [3]. Next [2]."))
                .hasSize(2);
    }
}
