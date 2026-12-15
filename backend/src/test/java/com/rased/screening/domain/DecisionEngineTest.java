package com.rased.screening.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.shared.ListVersionId;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** TC-12 (AC-US-10.1, AC-US-10.2): decisions carry evidence and versions, and are a sealed type. */
class DecisionEngineTest {

    private static final ListVersionId OFAC = new ListVersionId("OFAC_SDN", 3);
    private static final Versions VERSIONS =
            new Versions(List.of(OFAC), "thresholds-v2", Versions.NO_MODEL, "rules-v1");

    private final DecisionEngine engine = new DecisionEngine();

    private static NameHit hit(String ref, String score, boolean hit) {
        BigDecimal s = new BigDecimal(score);
        return new NameHit(OFAC, ref, "name", java.util.Set.of(), Map.of(), s, List.of(), s, hit);
    }

    @Test
    void noHit_isAPass_withTheClosestCandidatesAsEvidence() {
        Decision d = engine.decide(Map.of(PartyRole.CREDITOR, List.of(hit("A", "0.40", false))), VERSIONS);

        assertThat(d).isInstanceOf(Decision.Pass.class);
        assertThat(d.evidence().nameHits()).hasSize(1);
        assertThat(d.riskScore()).isEqualByComparingTo("0.40");
    }

    @Test
    void anyHit_isAHold_forSanctionsMatch() {
        Decision d = engine.decide(
                Map.of(
                        PartyRole.DEBTOR, List.of(hit("A", "0.30", false)),
                        PartyRole.CREDITOR, List.of(hit("B", "0.91", true))),
                VERSIONS);

        assertThat(d)
                .isInstanceOfSatisfying(
                        Decision.Hold.class, h -> assertThat(h.reasons()).containsExactly(HoldReason.SANCTIONS_MATCH));
        assertThat(d.riskScore()).isEqualByComparingTo("0.91");
    }

    @Test
    void noListVersion_isAlwaysHeld_asScreeningUnavailable() { // fail closed, ADR-0003
        Versions none = new Versions(List.of(), "thresholds-v2", Versions.NO_MODEL, "rules-v1");

        Decision d = engine.decide(Map.of(), none);

        assertThat(d)
                .isInstanceOfSatisfying(
                        Decision.Hold.class,
                        h -> assertThat(h.reasons()).containsExactly(HoldReason.SCREENING_UNAVAILABLE));
        assertThat(d.riskScore()).isEqualByComparingTo("1");
    }

    @Test
    void evidence_keepsEveryHit_andTheThreeClosestNonHits_bestFirst() {
        var scored = new ArrayList<NameHit>();
        scored.add(hit("low1", "0.10", false));
        scored.add(hit("hit1", "0.80", true));
        scored.add(hit("low2", "0.20", false));
        scored.add(hit("hit2", "0.95", true));
        scored.add(hit("low3", "0.30", false));
        scored.add(hit("low4", "0.40", false));
        scored.add(hit("low5", "0.50", false));

        Decision d = engine.decide(Map.of(PartyRole.CREDITOR, scored), VERSIONS);

        assertThat(d.evidence().nameHits())
                .extracting(p -> p.hit().entryRef())
                .containsExactly("hit2", "hit1", "low5", "low4", "low3");
    }

    @Test
    void everyDecision_hasVersionsAndEvidence() { // AC-US-10.1
        for (Decision d : List.of(
                engine.decide(Map.of(), VERSIONS),
                engine.decide(Map.of(PartyRole.DEBTOR, List.of(hit("A", "0.9", true))), VERSIONS),
                DecisionEngine.unavailable(VERSIONS))) {
            assertThat(d.versions().lists()).isNotNull();
            assertThat(d.versions().rules()).isNotBlank();
            assertThat(d.versions().model()).isNotBlank();
            assertThat(d.evidence()).isNotNull();
            String kind = switch (d) { // AC-US-10.2: the compiler checks both cases are handled
                case Decision.Pass p -> "pass";
                case Decision.Hold h -> "hold";
            };
            assertThat(kind).isNotBlank();
        }
    }

    @Test
    void sameInput_sameDecision() { // pure: needed for replay
        Map<PartyRole, List<NameHit>> scored = Map.of(PartyRole.DEBTOR, List.of(hit("A", "0.9", true)));

        assertThat(engine.decide(scored, VERSIONS)).isEqualTo(engine.decide(scored, VERSIONS));
    }
}
