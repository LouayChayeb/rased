package com.rased.screening.domain;

import java.util.List;
import java.util.Objects;

/**
 * Why the decision came out as it did (FR-SCR-04): the scored candidates of each party, best
 * first. Rule hits and the anomaly result join in week 4.
 *
 * @param nameHits every candidate that is a hit, plus the closest non-hits so a Pass can be
 *     explained too
 */
public record Evidence(List<PartyHit> nameHits) {

    public Evidence {
        nameHits = List.copyOf(nameHits);
    }

    /** One scored candidate for one party of the payment. */
    public record PartyHit(PartyRole party, NameHit hit) {
        public PartyHit {
            Objects.requireNonNull(party, "party");
            Objects.requireNonNull(hit, "hit");
        }
    }
}
