package com.rased.intake.domain;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.Objects;

/**
 * An amount in a currency. Always {@link BigDecimal}, never floating point: 0.1 + 0.2 is not 0.3
 * in a {@code double}, and a bank cannot lose a millime.
 *
 * @param amount positive, with no more decimals than the currency allows (TND 3, EUR 2)
 * @param currency ISO 4217
 */
public record Money(BigDecimal amount, Currency currency) {

    public Money {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        if (amount.stripTrailingZeros().scale() > Math.max(0, currency.getDefaultFractionDigits())) {
            throw new IllegalArgumentException("too many decimals for " + currency);
        }
    }
}
