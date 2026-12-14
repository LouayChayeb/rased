package com.rased.intake.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reads stored payments: for the case screen (FR-CAS-05) and for re-screening (FR-LST-04). */
public interface PaymentLookup {

    /** The payment as it was received, with accounts masked; empty if unknown. */
    Optional<PaymentDetails> find(UUID paymentId);

    /** Every distinct counterparty in payments received since then, most recent first (US-03). */
    List<KnownParty> partiesSeenSince(Instant since);
}
