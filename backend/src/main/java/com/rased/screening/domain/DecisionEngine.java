package com.rased.screening.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Turns scored candidates into a {@link Decision} (US-10, FR-SCR-04).
 *
 * <p>Pure function: no clock, no randomness, no I/O. The same input always gives the same
 * decision, which is what makes replay possible (ADR-0009).
 *
 * <ul>
 *   <li>No list version available: {@code Hold(SCREENING_UNAVAILABLE)}. Screening against
 *       nothing must never pass a payment (fail closed, ADR-0003).
 *   <li>Any candidate at or above the threshold: {@code Hold(SANCTIONS_MATCH)}.
 *   <li>Any behaviour rule fired (US-18): {@code Hold} with that rule's reason too, and a risk of
 *       at least {@value #RULE_HIT_RISK}, so rule alerts rank below clear name matches.
 *   <li>Otherwise {@code Pass}.
 * </ul>
 *
 * <p>The evidence keeps every hit and, per party, the closest {@value #CLOSEST_NON_HITS}
 * non-hits, best first, so an analyst can see what almost matched.
 */
public final class DecisionEngine {

    static final int CLOSEST_NON_HITS = 3;

    /** Lowest risk score of a payment held by a behaviour rule. */
    public static final String RULE_HIT_RISK = "0.6";

    private static final Comparator<NameHit> BEST_FIRST = Comparator.comparing(NameHit::finalScore)
            .reversed()
            .thenComparing(h -> h.listVersion().toString())
            .thenComparing(NameHit::entryRef);

    public Decision decide(Map<PartyRole, List<NameHit>> scored, Versions versions) {
        return decide(scored, List.of(), versions);
    }

    public Decision decide(Map<PartyRole, List<NameHit>> scored, List<Evidence.RuleHit> ruleHits, Versions versions) {
        Objects.requireNonNull(scored, "scored");
        Objects.requireNonNull(ruleHits, "ruleHits");
        Objects.requireNonNull(versions, "versions");
        if (versions.lists().isEmpty()) {
            return unavailable(versions);
        }

        var evidence = new ArrayList<Evidence.PartyHit>();
        boolean anyHit = false;
        BigDecimal risk = BigDecimal.ZERO;
        for (PartyRole role : PartyRole.values()) {
            List<NameHit> sorted = scored.getOrDefault(role, List.of()).stream()
                    .sorted(BEST_FIRST)
                    .toList();
            int nonHits = 0;
            for (NameHit hit : sorted) {
                if (hit.hit()) {
                    anyHit = true;
                } else if (nonHits++ >= CLOSEST_NON_HITS) {
                    continue;
                }
                evidence.add(new Evidence.PartyHit(role, hit));
                risk = risk.max(hit.finalScore());
            }
        }

        var reasons = new ArrayList<HoldReason>();
        if (anyHit) {
            reasons.add(HoldReason.SANCTIONS_MATCH);
        }
        for (Evidence.RuleHit rule : ruleHits) {
            if (!reasons.contains(rule.reason())) {
                reasons.add(rule.reason());
            }
            risk = risk.max(new BigDecimal(RULE_HIT_RISK));
        }
        var allEvidence = new Evidence(evidence, ruleHits);
        if (!reasons.isEmpty()) {
            return new Decision.Hold(reasons, allEvidence, versions, risk);
        }
        return new Decision.Pass(allEvidence, versions, risk);
    }

    /** Hold used whenever screening could not run (fail closed): risk 1 so it is reviewed first. */
    public static Decision.Hold unavailable(Versions versions) {
        return new Decision.Hold(
                List.of(HoldReason.SCREENING_UNAVAILABLE), new Evidence(List.of()), versions, BigDecimal.ONE);
    }
}
