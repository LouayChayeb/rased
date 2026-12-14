package com.rased.intake.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A stored payment as other modules see it.
 *
 * @param paymentId the payment
 * @param endToEndId the channel's reference
 * @param debtor who pays
 * @param creditor who is paid
 * @param amount the amount
 * @param currency ISO 4217 code
 * @param remittanceInfo the payment's message, when there is one
 * @param channel {@code TRANSFER}, {@code WALLET} or {@code CARD}
 * @param receivedAt when Rased received it, UTC
 */
public record PaymentDetails(
        UUID paymentId,
        String endToEndId,
        Party debtor,
        Party creditor,
        BigDecimal amount,
        String currency,
        Optional<String> remittanceInfo,
        String channel,
        Instant receivedAt) {

    public PaymentDetails {
        Objects.requireNonNull(paymentId, "paymentId");
        Objects.requireNonNull(debtor, "debtor");
        Objects.requireNonNull(creditor, "creditor");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(remittanceInfo, "remittanceInfo");
    }

    /**
     * Debtor or creditor.
     *
     * @param name as written, any script
     * @param accountMasked first and last four characters only, for every screen but the case
     *     screen
     * @param account the full number, decrypted; only for the case screen (FR-CAS-07). Empty for
     *     payments stored before it was kept
     * @param country ISO 3166 alpha-2 country of the account
     * @param birthYear when the channel sent it
     * @param nationality ISO 3166 alpha-2, when the channel sent it
     */
    public record Party(
            String name,
            String accountMasked,
            Optional<String> account,
            String country,
            Optional<Integer> birthYear,
            Optional<String> nationality) {

        public Party {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(account, "account");
            Objects.requireNonNull(birthYear, "birthYear");
            Objects.requireNonNull(nationality, "nationality");
        }
    }
}
