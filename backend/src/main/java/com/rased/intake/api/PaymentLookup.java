package com.rased.intake.api;

import java.util.Optional;
import java.util.UUID;

/** Reads stored payments, for the case screen (FR-CAS-05). */
public interface PaymentLookup {

    /** The payment as it was received, with accounts masked; empty if unknown. */
    Optional<PaymentDetails> find(UUID paymentId);
}
