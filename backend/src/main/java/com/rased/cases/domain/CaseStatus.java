package com.rased.cases.domain;

/** Where a case is in its life (state machine in ARCHITECTURE_DIAGRAMS.md). */
public enum CaseStatus {
    /** Just created from a held payment; nobody has looked at it yet. */
    OPEN,
    /** An analyst has opened it. */
    IN_REVIEW,
    /** Cleared or escalated in a way that needs a supervisor's approval (four-eyes). */
    PENDING_APPROVAL,
    /** Closed: the payment may go ahead. */
    CLEARED,
    /** Confirmed suspicious; a report is being prepared. */
    ESCALATED,
    /** Closed: the report draft is saved. */
    REPORT_DRAFTED;

    /** Statuses that still need someone's work, shown in the alert queue by default. */
    public boolean isOpen() {
        return this == OPEN || this == IN_REVIEW;
    }
}
