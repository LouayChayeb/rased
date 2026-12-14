package com.rased.screening.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * The outcome of screening one payment (AC-US-10.2): {@link Pass} or {@link Hold}, never a string
 * status. Because the interface is sealed, a {@code switch} over a decision must handle both, and
 * the compiler checks it.
 */
public sealed interface Decision permits Decision.Pass, Decision.Hold {

    Evidence evidence();

    Versions versions();

    /** 0 to 1: the highest final name score, used to rank alerts. */
    BigDecimal riskScore();

    record Pass(Evidence evidence, Versions versions, BigDecimal riskScore) implements Decision {
        public Pass {
            Objects.requireNonNull(evidence, "evidence");
            Objects.requireNonNull(versions, "versions");
            Objects.requireNonNull(riskScore, "riskScore");
        }
    }

    record Hold(List<HoldReason> reasons, Evidence evidence, Versions versions, BigDecimal riskScore)
            implements Decision {
        public Hold {
            reasons = List.copyOf(reasons);
            if (reasons.isEmpty()) {
                throw new IllegalArgumentException("a hold needs at least one reason");
            }
            Objects.requireNonNull(evidence, "evidence");
            Objects.requireNonNull(versions, "versions");
            Objects.requireNonNull(riskScore, "riskScore");
        }
    }
}
