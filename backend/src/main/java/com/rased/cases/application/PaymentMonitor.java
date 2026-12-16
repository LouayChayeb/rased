package com.rased.cases.application;

import com.rased.intake.api.PaymentDetails;
import com.rased.intake.api.PaymentLookup;
import com.rased.screening.api.DecisionQuery;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningResult;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Payment monitoring: every screened payment, newest first, with its outcome. Accounts are masked
 * here; the full number stays on the case screen (FR-CAS-07).
 */
@Service
public class PaymentMonitor {

    /** A text search looks at this many matching payments at most, newest first. */
    public static final int SEARCH_LIMIT = 1000;

    private final ScreeningApi screening;
    private final PaymentLookup payments;

    public PaymentMonitor(ScreeningApi screening, PaymentLookup payments) {
        this.screening = screening;
        this.payments = payments;
    }

    /** One row: the decision, and the payment it decided (empty once retention removed it). */
    public record Row(ScreeningResult decision, Optional<PaymentDetails> payment) {}

    public record Page(List<Row> items, int page, int size, long total) {}

    /**
     * @param text a payment reference, a party name, or a payment id; blank for every payment
     */
    public Page list(
            Optional<ScreeningResult.Outcome> outcome,
            Optional<Instant> from,
            Optional<Instant> to,
            Optional<String> text,
            int page,
            int size) {
        Optional<List<UUID>> ids =
                text.map(String::trim).filter(t -> !t.isEmpty()).map(t -> payments.idsMatching(t, SEARCH_LIMIT));
        var query = new DecisionQuery(outcome, from, to, ids, page, size);
        if (ids.isPresent() && ids.get().isEmpty()) {
            return new Page(List.of(), page, size, 0);
        }
        DecisionQuery.Page decisions = screening.decisions(query);
        Map<UUID, PaymentDetails> byId =
                payments
                        .findMasked(decisions.items().stream()
                                .map(ScreeningResult::paymentId)
                                .toList())
                        .stream()
                        .collect(Collectors.toMap(PaymentDetails::paymentId, Function.identity()));
        List<Row> rows = decisions.items().stream()
                .map(d -> new Row(d, Optional.ofNullable(byId.get(d.paymentId()))))
                .toList();
        return new Page(rows, page, size, decisions.total());
    }
}
