package com.rased.monitoring.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * What the behaviour rules need to know about one payment.
 *
 * @param paymentId the payment; counted once even if evaluated again
 * @param customer who pays: the channel's customer id, or the debtor account when there is none.
 *     Only a hash of it is stored in Redis.
 * @param amount how much, in {@code currency}
 * @param currency ISO 4217 code, e.g. {@code TND}
 * @param creditorCountry ISO 3166 alpha-2 country of the payee
 * @param at when the payment was received, UTC; windows are measured from it
 */
public record PaymentActivity(
        UUID paymentId, String customer, BigDecimal amount, String currency, String creditorCountry, Instant at) {

    public PaymentActivity {
        Objects.requireNonNull(paymentId, "paymentId");
        Objects.requireNonNull(customer, "customer");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(creditorCountry, "creditorCountry");
        Objects.requireNonNull(at, "at");
        if (customer.isBlank()) {
            throw new IllegalArgumentException("customer must not be blank");
        }
    }
}
