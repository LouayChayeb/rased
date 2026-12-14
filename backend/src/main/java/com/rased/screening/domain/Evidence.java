package com.rased.screening.domain;

import java.util.List;
import java.util.Objects;

/**
 * Why the decision came out as it did (FR-SCR-04): the scored candidates of each party, best
 * first, and the behaviour rules that fired (US-18).
 *
 * @param nameHits every candidate that is a hit, plus the closest non-hits so a Pass can be
 *     explained too
 * @param ruleHits behaviour rules that fired, in the rule set's order
 */
public record Evidence(List<PartyHit> nameHits, List<RuleHit> ruleHits) {

    public Evidence {
        nameHits = List.copyOf(nameHits);
        ruleHits = List.copyOf(ruleHits);
    }

    /** Evidence with name hits only. */
    public Evidence(List<PartyHit> nameHits) {
        this(nameHits, List.of());
    }

    /**
     * A behaviour rule that fired.
     *
     * @param reason the hold reason it gives
     * @param detail what was seen, for the analyst
     */
    public record RuleHit(HoldReason reason, String detail) {
        public RuleHit {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /** One scored candidate for one party of the payment. */
    public record PartyHit(PartyRole party, NameHit hit) {
        public PartyHit {
            Objects.requireNonNull(party, "party");
            Objects.requireNonNull(hit, "hit");
        }
    }
}
