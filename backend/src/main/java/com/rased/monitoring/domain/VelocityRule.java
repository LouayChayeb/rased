package com.rased.monitoring.domain;

import com.rased.monitoring.api.MonitoringResult.RuleHit;
import com.rased.monitoring.api.PaymentActivity;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Velocity (FR-MON-01, AC-US-18.2): too many payments in a short window, or too much money in a
 * longer one. The amount limit only adds up payments in its own currency: converting currencies
 * would need exchange rates, which Rased does not have (KNOWN_LIMITATIONS).
 *
 * @param countWindow e.g. 60 minutes
 * @param maxCount more payments than this in {@code countWindow} fire the rule
 * @param amountWindow e.g. 24 hours
 * @param maxAmount a total above this in {@code amountWindow} fires the rule
 * @param currency the currency of {@code maxAmount}
 */
public record VelocityRule(
        Duration countWindow, int maxCount, Duration amountWindow, BigDecimal maxAmount, String currency)
        implements Rule {

    public static final String CODE = "VELOCITY";

    public VelocityRule {
        Objects.requireNonNull(countWindow, "countWindow");
        Objects.requireNonNull(amountWindow, "amountWindow");
        Objects.requireNonNull(maxAmount, "maxAmount");
        Objects.requireNonNull(currency, "currency");
        if (maxCount < 1) {
            throw new IllegalArgumentException("maxCount must be at least 1");
        }
    }

    @Override
    public Optional<RuleHit> evaluate(PaymentActivity payment, CustomerHistory history) {
        int count = history.within(countWindow, payment.at()).size();
        if (count > maxCount) {
            return Optional.of(new RuleHit(
                    CODE,
                    "%d payments within %s (limit %d)".formatted(count, Windows.describe(countWindow), maxCount)));
        }
        if (!currency.equals(payment.currency())) {
            return Optional.empty();
        }
        List<RecordedPayment> sameCurrency = history.within(amountWindow, payment.at()).stream()
                .filter(p -> currency.equals(p.currency()))
                .toList();
        BigDecimal total = sameCurrency.stream().map(RecordedPayment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.compareTo(maxAmount) > 0) {
            return Optional.of(new RuleHit(
                    CODE,
                    "%s %s in total within %s (limit %s)"
                            .formatted(
                                    Rule.amount(total),
                                    currency,
                                    Windows.describe(amountWindow),
                                    Rule.amount(maxAmount))));
        }
        return Optional.empty();
    }
}
