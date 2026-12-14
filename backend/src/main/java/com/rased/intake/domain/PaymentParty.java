package com.rased.intake.domain;

import java.util.Objects;
import java.util.Optional;

/**
 * Debtor or creditor of a payment.
 *
 * @param name as written, any script
 * @param account IBAN or other account number; shown only masked ({@link AccountMask})
 * @param country ISO 3166 alpha-2 country of the account
 * @param customerId the bank's customer id, when the channel sends it
 * @param birthYear when the channel sends it (secondary screening check)
 * @param nationality ISO 3166 alpha-2, when the channel sends it (secondary screening check)
 */
public record PaymentParty(
        String name,
        String account,
        String country,
        Optional<String> customerId,
        Optional<Integer> birthYear,
        Optional<String> nationality) {

    public PaymentParty {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(country, "country");
        Objects.requireNonNull(customerId, "customerId");
        Objects.requireNonNull(birthYear, "birthYear");
        Objects.requireNonNull(nationality, "nationality");
    }
}
