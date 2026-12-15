package com.rased.monitoring.api;

import java.util.List;
import java.util.Objects;

/**
 * The behaviour rules' answer for one payment.
 *
 * @param rulesVersion the rule file used, e.g. {@code rules-v1}; stored with the decision (AC-US-18.4)
 * @param hits the rules that fired, empty when none did
 */
public record MonitoringResult(String rulesVersion, List<RuleHit> hits) {

    public MonitoringResult {
        Objects.requireNonNull(rulesVersion, "rulesVersion");
        hits = List.copyOf(hits);
    }

    /**
     * One rule that fired.
     *
     * @param rule {@code VELOCITY}, {@code STRUCTURING} or {@code NEW_HIGH_RISK_COUNTRY}, the same
     *     names as screening's hold reasons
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
