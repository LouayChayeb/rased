package com.rased.monitoring.domain;

import com.rased.monitoring.api.MonitoringResult.RuleHit;
import com.rased.monitoring.api.PaymentActivity;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * Structuring (FR-MON-02, AC-US-18.1): several payments just under a reporting limit in a short
 * window, the classic way to split one large transfer so no single payment gets reported. Example:
 * 5 × 4,900 TND within an hour, when 5,000 TND is the limit.
 *
 * <p>Fires on the payment that brings the count to {@code minCount}, and on every later one in
 * the band while the window still holds enough of them.
 *
 * @param reportingLimit the limit being avoided, e.g. 5,000
 * @param bandFrom a payment counts when its amount is at least this and below the limit
 * @param currency the currency of the limit; other currencies never count
 * @param window e.g. 60 minutes
 * @param minCount this many payments in the band within the window fire the rule
 */
public record StructuringRule(
        BigDecimal reportingLimit, BigDecimal bandFrom, String currency, Duration window, int minCount)
        implements Rule {

    public static final String CODE = "STRUCTURING";

    public StructuringRule {
        Objects.requireNonNull(reportingLimit, "reportingLimit");
        Objects.requireNonNull(bandFrom, "bandFrom");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(window, "window");
        if (bandFrom.compareTo(reportingLimit) >= 0) {
            throw new IllegalArgumentException("bandFrom must be below reportingLimit");
        }
        if (minCount < 2) {
            throw new IllegalArgumentException("minCount must be at least 2");
        }
    }

    @Override
    public Optional<RuleHit> evaluate(PaymentActivity payment, CustomerHistory history) {
        if (!currency.equals(payment.currency()) || !inBand(payment.amount())) {
            return Optional.empty();
        }
        long count = history.within(window, payment.at()).stream()
                .filter(p -> currency.equals(p.currency()) && inBand(p.amount()))
                .count();
        if (count < minCount) {
            return Optional.empty();
        }
        return Optional.of(new RuleHit(
                CODE,
                "%d payments between %s and %s %s within %s, just under the %s %s limit"
                        .formatted(
                                count,
                                Rule.amount(bandFrom),
                                Rule.amount(reportingLimit),
                                currency,
                                Windows.describe(window),
                                Rule.amount(reportingLimit),
                                currency)));
    }

    private boolean inBand(BigDecimal amount) {
        return amount.compareTo(bandFrom) >= 0 && amount.compareTo(reportingLimit) < 0;
    }
}
