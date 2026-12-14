package com.rased.intake.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A payment received for screening (FR-INT-01), with ISO 20022-style fields.
 *
 * @param id assigned by Rased
 * @param idempotencyKey the channel's key for this payment; a retry reuses it (FR-INT-03)
 * @param endToEndId the channel's own reference
 * @param debtor who pays
 * @param creditor who is paid
 * @param instructedAmount how much
 * @param remittanceInformation free text, e.g. "Invoice 2026-17"
 * @param channel transfer, wallet or card
 * @param requestedExecutionDate when the channel wants it executed
 * @param receivedAt when Rased received it, UTC
 */
public record Payment(
        UUID id,
        String idempotencyKey,
        String endToEndId,
        PaymentParty debtor,
        PaymentParty creditor,
        Money instructedAmount,
        Optional<String> remittanceInformation,
        Channel channel,
        Optional<LocalDate> requestedExecutionDate,
        Instant receivedAt) {

    public Payment {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(endToEndId, "endToEndId");
        Objects.requireNonNull(debtor, "debtor");
        Objects.requireNonNull(creditor, "creditor");
        Objects.requireNonNull(instructedAmount, "instructedAmount");
        Objects.requireNonNull(remittanceInformation, "remittanceInformation");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(requestedExecutionDate, "requestedExecutionDate");
        Objects.requireNonNull(receivedAt, "receivedAt");
    }

    /**
     * SHA-256 of everything the channel sent, in a fixed order, so the same payment sent twice
     * (even with different JSON spacing, key order, or "4900" vs "4900.000") gives the same hash,
     * and any change to a field gives a different one. Rased's own fields (id, received time) are
     * left out. Used to detect an idempotency key reused for a different payment (FR-INT-03).
     */
    public String bodyHash() {
        List<String> fields = List.of(
                endToEndId,
                party(debtor),
                party(creditor),
                instructedAmount.amount().stripTrailingZeros().toPlainString(),
                instructedAmount.currency().getCurrencyCode(),
                remittanceInformation.orElse(""),
                channel.name(),
                requestedExecutionDate.map(LocalDate::toString).orElse(""));
        return sha256(String.join("\u001f", fields.stream().map(Payment::escape).toList()));
    }

    private static String party(PaymentParty p) {
        return String.join(
                "\u001e",
                escape(p.name()),
                escape(p.account()),
                p.country(),
                escape(p.customerId().orElse("")),
                p.birthYear().map(String::valueOf).orElse(""),
                p.nationality().orElse(""));
    }

    /** Makes the separators safe inside values. */
    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\u001f", "\\u").replace("\u001e", "\\r");
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 missing from the JDK", e);
        }
    }
}
