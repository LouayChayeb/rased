package com.rased.screening.domain;

import com.rased.shared.ListVersionId;
import java.util.List;
import java.util.Objects;

/**
 * Everything a decision depended on, so it can be replayed (AC-US-10.1, ADR-0009). None of the
 * fields is ever null.
 *
 * @param lists the list versions searched, one per source; empty only when no list was available,
 *     which always gives {@code Hold(SCREENING_UNAVAILABLE)}
 * @param rules version of the scoring rules ({@code thresholds.yaml}), e.g. {@code thresholds-v2}
 * @param model version of the anomaly model, or {@link #NO_MODEL} until the model exists (week 4)
 * @param monitoring version of the behaviour rules ({@code monitoring/rules-vN.yaml}), or {@link
 *     #NO_MONITORING} when they could not run
 */
public record Versions(List<ListVersionId> lists, String rules, String model, String monitoring) {

    /** Model version recorded while no anomaly model is part of the decision. */
    public static final String NO_MODEL = "none";

    /** Behaviour rules version recorded when they did not run (e.g. Redis unavailable). */
    public static final String NO_MONITORING = "none";

    public Versions {
        lists = List.copyOf(lists);
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(monitoring, "monitoring");
    }
}
