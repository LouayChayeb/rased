package com.rased.screening.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A payment to screen: its id and the two parties whose names are checked.
 *
 * @param paymentId the payment, one decision per payment
 * @param debtor who pays
 * @param creditor who is paid
 * @param activity what the behaviour rules look at (US-18)
 */
public record ScreeningRequest(UUID paymentId, PartyToScreen debtor, PartyToScreen creditor, Activity activity) {

    public ScreeningRequest {
        Objects.requireNonNull(paymentId, "paymentId");
        Objects.requireNonNull(debtor, "debtor");
        Objects.requireNonNull(creditor, "creditor");
        Objects.requireNonNull(activity, "activity");
    }

    /**
     * The payment's money movement, for the behaviour rules.
     *
     * @param customer who pays: the channel's customer id, else the debtor account
     * @param amount how much
     * @param currency ISO 4217 code
     * @param creditorCountry ISO 3166 alpha-2 country of the payee
     * @param receivedAt when Rased received the payment, UTC
     */
    public record Activity(
            String customer, BigDecimal amount, String currency, String creditorCountry, Instant receivedAt) {

        public Activity {
            Objects.requireNonNull(customer, "customer");
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(currency, "currency");
            Objects.requireNonNull(creditorCountry, "creditorCountry");
            Objects.requireNonNull(receivedAt, "receivedAt");
        }
    }

    /**
     * One party as given by the payment channel.
     *
     * @param name the name as written, any script
     * @param birthYear year of birth when the channel sends it
     * @param nationality ISO 3166 alpha-2 code when the channel sends it
     */
    public record PartyToScreen(String name, Optional<Integer> birthYear, Optional<String> nationality) {

        public PartyToScreen {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(birthYear, "birthYear");
            Objects.requireNonNull(nationality, "nationality");
        }

        public static PartyToScreen named(String name) {
            return new PartyToScreen(name, Optional.empty(), Optional.empty());
        }
    }
}
