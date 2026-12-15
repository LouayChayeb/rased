package com.rased.audit.application;

import com.rased.intake.api.PaymentDetails;
import com.rased.intake.api.PaymentLookup;
import com.rased.screening.api.ReplayReport;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningRequest.PartyToScreen;
import com.rased.screening.api.ScreeningResult;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Answers the inspector's "why was this payment let through on 3 March?" (US-25, FR-AUD-03): loads
 * the payment as it was received and asks screening to run its decision again with the versions it
 * recorded. Used by {@code POST /api/v1/decisions/{id}/replay} and the {@code replay} command.
 */
@Service
public class ReplayService {

    private final ScreeningApi screening;
    private final PaymentLookup payments;

    public ReplayService(ScreeningApi screening, PaymentLookup payments) {
        this.screening = screening;
        this.payments = payments;
    }

    /** The payment's inputs and the replay; empty when there is no such decision. */
    public Optional<Replay> replay(UUID decisionId) {
        Optional<ScreeningResult> decision = screening.decision(decisionId);
        if (decision.isEmpty()) {
            return Optional.empty();
        }
        UUID paymentId = decision.get().paymentId();
        PaymentDetails payment = payments.find(paymentId)
                .orElseThrow(() -> new IllegalStateException(
                        "payment " + paymentId + " of decision " + decisionId + " is no longer stored"));
        ReplayReport report = screening.replay(decisionId, party(payment.debtor()), party(payment.creditor()));
        return Optional.of(new Replay(payment, decision.get(), report));
    }

    private static PartyToScreen party(PaymentDetails.Party p) {
        return new PartyToScreen(p.name(), p.birthYear(), p.nationality());
    }

    /**
     * @param payment the inputs, as received (accounts masked)
     * @param decision the stored decision
     * @param report the replay and its comparison
     */
    public record Replay(PaymentDetails payment, ScreeningResult decision, ReplayReport report) {}
}
