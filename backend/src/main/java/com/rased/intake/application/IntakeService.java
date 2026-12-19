package com.rased.intake.application;

import com.rased.intake.api.KnownParty;
import com.rased.intake.api.PaymentDetails;
import com.rased.intake.api.PaymentLookup;
import com.rased.intake.domain.FieldError;
import com.rased.intake.domain.Payment;
import com.rased.intake.domain.PaymentDraft;
import com.rased.intake.domain.PaymentParty;
import com.rased.intake.domain.PaymentValidator;
import com.rased.intake.port.PaymentStore;
import com.rased.intake.port.PaymentStore.StoredPayment;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningRequest;
import com.rased.screening.api.ScreeningRequest.PartyToScreen;
import com.rased.screening.api.ScreeningResult;
import com.rased.shared.Ids;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Receives a payment (US-05, US-07): validate → store under its idempotency key → screen → answer.
 * The REST controller uses it now, and the Kafka listener will use it too (ADR-0008).
 *
 * <p><b>Idempotency (FR-INT-03).</b> A channel may send the same payment many times, for example
 * after a timeout. The first request stores the payment; every later request with the same key
 * gets the same stored decision back, and nothing is screened twice. The same key with a
 * different payment is refused, because answering with the decision of another payment would be
 * dangerous. Two concurrent requests with one key are safe too: the database's unique key lets
 * only one insert win, and screening stores at most one decision per payment.
 */
@Service
public class IntakeService implements PaymentLookup {

    private final PaymentValidator validator = new PaymentValidator();
    private final PaymentStore store;
    private final ScreeningApi screening;
    private final Clock clock;

    public IntakeService(PaymentStore store, ScreeningApi screening, Clock clock) {
        this.store = store;
        this.screening = screening;
        this.clock = clock;
    }

    /**
     * @throws InvalidPaymentException the payment is invalid; nothing was stored or screened
     * @throws IdempotencyKeyReusedException the key belongs to a different payment
     */
    public ScreeningResult submit(String idempotencyKey, PaymentDraft draft) {
        List<FieldError> errors = validator.validate(draft);
        if (!errors.isEmpty()) {
            throw new InvalidPaymentException(errors);
        }
        Payment payment = validator.toPayment(
                draft, Ids.newId(), idempotencyKey, clock.instant().truncatedTo(ChronoUnit.MICROS));

        if (!store.insert(payment)) {
            StoredPayment stored = store.findByKey(idempotencyKey)
                    .orElseThrow(() -> new IllegalStateException("payment for an existing key not found"));
            if (!stored.bodyHash().equals(payment.bodyHash())) {
                throw new IdempotencyKeyReusedException();
            }
            // Same payment again. Screening returns the stored decision, or screens now if a crash
            // stopped the first request between storing the payment and storing its decision.
            // The stored payment has the same body (same hash); only its id and time are its own.
            return screening.screen(request(stored.id(), payment));
        }
        return screening.screen(request(payment.id(), payment));
    }

    @Override
    public Optional<PaymentDetails> find(UUID paymentId) {
        return store.findDetails(paymentId);
    }

    @Override
    public List<KnownParty> partiesSeenSince(Instant since) {
        return store.partiesSeenSince(since);
    }

    @Override
    public List<PaymentDetails> findMasked(Collection<UUID> paymentIds) {
        return store.findMasked(paymentIds);
    }

    @Override
    public List<PaymentDetails> findMaskedByParty(String name, int limit) {
        return store.findMaskedByParty(name, limit);
    }

    @Override
    public List<PaymentDetails> findMaskedByAccount(String accountMasked, int limit) {
        return store.findMaskedByAccount(accountMasked, limit);
    }

    @Override
    public List<UUID> idsMatching(String text, int limit) {
        return store.idsMatching(text, limit);
    }

    /** The stored decision of a payment. */
    public Optional<ScreeningResult> decision(UUID paymentId) {
        return screening.decisionFor(paymentId);
    }

    private static ScreeningRequest request(UUID paymentId, Payment payment) {
        PaymentParty debtor = payment.debtor();
        var activity = new ScreeningRequest.Activity(
                debtor.customerId().map(id -> "customer:" + id).orElse("account:" + debtor.account()),
                payment.instructedAmount().amount(),
                payment.instructedAmount().currency().getCurrencyCode(),
                payment.creditor().country(),
                payment.receivedAt());
        return new ScreeningRequest(paymentId, party(debtor), party(payment.creditor()), activity);
    }

    private static PartyToScreen party(PaymentParty p) {
        return new PartyToScreen(p.name(), p.birthYear(), p.nationality());
    }
}
