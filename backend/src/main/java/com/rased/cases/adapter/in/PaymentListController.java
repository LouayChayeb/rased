package com.rased.cases.adapter.in;

import com.rased.cases.application.PaymentMonitor;
import com.rased.intake.api.PaymentDetails;
import com.rased.screening.api.ScreeningResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/v1/payments}: the payment monitoring list for analysts and supervisors. Reads
 * only; the channel's {@code POST} on the same path is in the intake module.
 */
@RestController
@RequestMapping("/api/v1/payments")
class PaymentListController {

    private final PaymentMonitor monitor;

    PaymentListController(PaymentMonitor monitor) {
        this.monitor = monitor;
    }

    /** A party as lists show it: the account masked. */
    record PartyRow(String name, String accountMasked, String country) {
        static PartyRow of(PaymentDetails.Party p) {
            return new PartyRow(p.name(), p.accountMasked(), p.country());
        }
    }

    /**
     * Scores and amounts are strings, as everywhere in the API. The payment fields are null when
     * retention has removed the payment but the decision is kept.
     */
    record PaymentRow(
            UUID paymentId,
            UUID decisionId,
            String endToEndId,
            Instant receivedAt,
            String amount,
            String currency,
            String channel,
            PartyRow debtor,
            PartyRow creditor,
            String outcome,
            String riskScore,
            List<String> holdReasons,
            Instant decidedAt) {

        static PaymentRow of(PaymentMonitor.Row row) {
            ScreeningResult d = row.decision();
            Optional<PaymentDetails> p = row.payment();
            return new PaymentRow(
                    d.paymentId(),
                    d.decisionId(),
                    p.map(PaymentDetails::endToEndId).orElse(null),
                    p.map(PaymentDetails::receivedAt).orElse(null),
                    p.map(x -> x.amount().stripTrailingZeros().toPlainString()).orElse(null),
                    p.map(PaymentDetails::currency).orElse(null),
                    p.map(PaymentDetails::channel).orElse(null),
                    p.map(x -> PartyRow.of(x.debtor())).orElse(null),
                    p.map(x -> PartyRow.of(x.creditor())).orElse(null),
                    d.outcome().name(),
                    d.riskScore().toPlainString(),
                    d.holdReasons(),
                    d.decidedAt());
        }
    }

    record PaymentPage(List<PaymentRow> items, int page, int size, long total) {}

    @GetMapping
    PaymentPage list(
            @RequestParam(required = false) ScreeningResult.Outcome outcome,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        PaymentMonitor.Page p = monitor.list(
                Optional.ofNullable(outcome),
                Optional.ofNullable(from),
                Optional.ofNullable(to),
                Optional.ofNullable(q),
                page,
                size);
        return new PaymentPage(p.items().stream().map(PaymentRow::of).toList(), p.page(), p.size(), p.total());
    }
}
