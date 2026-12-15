package com.rased.monitoring.api;

import java.util.List;
import java.util.Objects;

/**
 * The behaviour rules' answer for one payment.
 *
 * @param rulesVersion the rule file used, e.g. {@code rules-v1}; stored with the decision (AC-US-18.4)
 * @param modelVersion the anomaly model that scored the payment, or {@link #NO_MODEL} when it is
 *     switched off
 * @param hits the rules that fired, and {@code ANOMALY} when the model's score reached the hold
 *     level; empty when nothing fired
 */
public record MonitoringResult(String rulesVersion, String modelVersion, List<RuleHit> hits) {

    /** Model version when the anomaly model is switched off. */
    public static final String NO_MODEL = "none";

    public MonitoringResult {
        Objects.requireNonNull(rulesVersion, "rulesVersion");
        Objects.requireNonNull(modelVersion, "modelVersion");
        hits = List.copyOf(hits);
    }

    /** Rules only, no model. */
    public MonitoringResult(String rulesVersion, List<RuleHit> hits) {
        this(rulesVersion, NO_MODEL, hits);
    }

    /**
     * One rule that fired.
     *
     * @param rule {@code VELOCITY}, {@code STRUCTURING}, {@code NEW_HIGH_RISK_COUNTRY} or {@code
     *     ANOMALY}, the same names as screening's hold reasons
     * @param detail what was seen, in plain words for the analyst, e.g. "5 payments between 4,500
     *     and 4,999.999 TND within 60 minutes". Never contains a name or an account.
     */
    public record RuleHit(String rule, String detail) {
        public RuleHit {
            Objects.requireNonNull(rule, "rule");
            Objects.requireNonNull(detail, "detail");
        }
    }
}
