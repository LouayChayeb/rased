package com.rased.intake.port;

import com.rased.intake.api.KnownParty;
import com.rased.intake.api.PaymentDetails;
import com.rased.intake.domain.Payment;
import com.rased.intake.domain.PaymentParty;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of received payments. */
public interface PaymentStore {

    /**
     * Stores the payment unless its idempotency key is already taken. Returns false, and stores
     * nothing, when it is (a retry, or a concurrent request with the same key).
     */
    boolean insert(Payment payment);

    /** The stored payment with this id, accounts masked. */
    Optional<PaymentDetails> findDetails(UUID paymentId);

    List<KnownParty> partiesSeenSince(Instant since);

    /** Payments by id with masked accounts only (no decryption); unknown ids are left out. */
    List<PaymentDetails> findMasked(Collection<UUID> paymentIds);

    /** Newest payments with this payer or payee name (any case), masked accounts. */
    List<PaymentDetails> findMaskedByParty(String name, int limit);

    /** Newest payments from or to this masked account. */
    List<PaymentDetails> findMaskedByAccount(String accountMasked, int limit);

    /** Ids of payments whose reference or a party name contains the text, newest first. */
    List<UUID> idsMatching(String text, int limit);

    /** The payment stored under this key: its id and body hash. */
    Optional<StoredPayment> findByKey(String idempotencyKey);

    /**
     * Enough of a stored payment to answer a retry, or to screen it if a crash interrupted that.
     * The parties' accounts are masked: the full number is not kept yet (see KNOWN_LIMITATIONS).
     */
    record StoredPayment(UUID id, String bodyHash, PaymentParty debtor, PaymentParty creditor) {}
}
