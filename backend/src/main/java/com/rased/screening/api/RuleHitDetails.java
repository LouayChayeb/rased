package com.rased.screening.api;

import java.util.Objects;

/**
 * A behaviour rule that fired for a decision (US-18), as the case screen shows it.
 *
 * @param rule {@code VELOCITY}, {@code STRUCTURING} or {@code NEW_HIGH_RISK_COUNTRY}
 * @param detail what was seen, e.g. "5 payments between 4,500 and 5,000 TND within 60 minutes"
 */
public record RuleHitDetails(String rule, String detail) {

    public RuleHitDetails {
        Objects.requireNonNull(rule, "rule");
        Objects.requireNonNull(detail, "detail");
    }
}
