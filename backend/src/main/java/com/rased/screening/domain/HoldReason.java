package com.rased.screening.domain;

/** Why a payment is held. Rule and anomaly reasons are produced from week 4 (monitoring). */
public enum HoldReason {
    SANCTIONS_MATCH,
    VELOCITY,
    STRUCTURING,
    NEW_HIGH_RISK_COUNTRY,
    ANOMALY,
    LIST_UPDATE_MATCH,
    SCREENING_UNAVAILABLE
}
