package com.rased.monitoring.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** One earlier (or the current) payment of a customer, as kept in the live counters. */
public record RecordedPayment(UUID paymentId, BigDecimal amount, String currency, Instant at) {

    public RecordedPayment {
        Objects.requireNonNull(paymentId, "paymentId");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(at, "at");
    }
}
