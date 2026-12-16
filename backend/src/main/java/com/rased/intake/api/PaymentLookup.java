package com.rased.intake.api;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reads stored payments: for the case screen (FR-CAS-05) and for re-screening (FR-LST-04). */
public interface PaymentLookup {

    /** The payment as it was received, with accounts masked; empty if unknown. */
    Optional<PaymentDetails> find(UUID paymentId);

    /**
     * Several payments at once, for lists: accounts masked only, never the full number (FR-CAS-07
     * keeps that to the case screen). Unknown ids are left out.
     */
    List<PaymentDetails> findMasked(Collection<UUID> paymentIds);

    /**
     * The newest payments where this name (any case, written exactly so) is the payer or the
     * payee, at most {@code limit}; accounts masked.
     */
    List<PaymentDetails> findMaskedByParty(String name, int limit);

    /** The newest payments from or to this masked account, at most {@code limit}. */
    List<PaymentDetails> findMaskedByAccount(String accountMasked, int limit);

    /**
     * Payments whose reference or a party's name contains the text (any case), newest first, at
     * most {@code limit}.
     */
    List<UUID> idsMatching(String text, int limit);

    /** Every distinct counterparty in payments received since then, most recent first (US-03). */
    List<KnownParty> partiesSeenSince(Instant since);
}
