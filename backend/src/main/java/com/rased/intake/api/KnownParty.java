package com.rased.intake.api;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A counterparty the bank has paid or been paid by, for re-screening after a list update (US-03).
 * One per distinct name, birth year and nationality, with its most recent payment.
 *
 * @param name as written, any script
 * @param birthYear when a channel sent it
 * @param nationality ISO 3166 alpha-2, when a channel sent it
 * @param lastPaymentId the most recent payment with this party
 * @param role {@code DEBTOR} or {@code CREDITOR} in that payment
 * @param lastSeen when that payment was received
 */
public record KnownParty(
        String name,
        Optional<Integer> birthYear,
        Optional<String> nationality,
        UUID lastPaymentId,
        String role,
        Instant lastSeen) {

    public KnownParty {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(birthYear, "birthYear");
        Objects.requireNonNull(nationality, "nationality");
        Objects.requireNonNull(lastPaymentId, "lastPaymentId");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(lastSeen, "lastSeen");
    }
}
