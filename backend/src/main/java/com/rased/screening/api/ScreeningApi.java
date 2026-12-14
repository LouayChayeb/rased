package com.rased.screening.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Screens payments against the current sanctions lists (FR-SCR). */
public interface ScreeningApi {

    /**
     * Screens the payment's parties, stores the decision with its evidence and versions, and
     * returns it. When screening cannot run, the result is a Hold with reason {@code
     * SCREENING_UNAVAILABLE}, never a Pass (fail closed, ADR-0003).
     */
    ScreeningResult screen(ScreeningRequest request);

    /** The stored decision for a payment, if it was screened. */
    Optional<ScreeningResult> decisionFor(UUID paymentId);

    /** The evidence of a payment's stored decision, best first; empty if none was kept. */
    List<EvidenceDetails> evidenceFor(UUID paymentId);
}
