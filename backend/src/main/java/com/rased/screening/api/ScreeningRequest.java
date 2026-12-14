package com.rased.screening.api;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A payment to screen: its id and the two parties whose names are checked.
 *
 * @param paymentId the payment, one decision per payment
 * @param debtor who pays
 * @param creditor who is paid
 */
public record ScreeningRequest(UUID paymentId, PartyToScreen debtor, PartyToScreen creditor) {

    public ScreeningRequest {
        Objects.requireNonNull(paymentId, "paymentId");
        Objects.requireNonNull(debtor, "debtor");
        Objects.requireNonNull(creditor, "creditor");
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
