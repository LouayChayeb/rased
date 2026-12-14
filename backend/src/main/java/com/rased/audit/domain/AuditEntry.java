package com.rased.audit.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;

/**
 * One link of the audit hash chain (ADR-0009, FR-AUD-01).
 *
 * <p>{@code hash = SHA-256(canonicalForm)}, and the canonical form starts with {@code prevHash},
 * the previous entry's hash. So each entry "seals" the one before it: changing any value of any
 * entry changes its hash, which no longer matches the next entry's {@code prevHash}, and the
 * verifier finds the break (AC-US-24.3).
 *
 * @param seq position in the chain, 1, 2, 3... without gaps
 * @param eventType what happened, e.g. {@code DECISION_MADE}
 * @param actor who did it: {@code system} or a user id
 * @param at when, UTC, microsecond precision (what PostgreSQL stores)
 * @param listVersion list versions involved, comma separated
 * @param ruleVersion rules version involved
 * @param modelVersion model version involved
 * @param payload the details as JSON text, exactly as stored and hashed; never names or accounts
 * @param prevHash hash of entry {@code seq - 1}; {@link #GENESIS} for the first entry
 * @param hash SHA-256 of {@link #canonicalForm()}, 64 hex characters
 */
public record AuditEntry(
        long seq,
        String eventType,
        String actor,
        Instant at,
        String listVersion,
        String ruleVersion,
        String modelVersion,
        String payload,
        String prevHash,
        String hash) {

    /** The "previous hash" of the very first entry. */
    public static final String GENESIS = "0".repeat(64);

    private static final char SEPARATOR = '\n';

    public AuditEntry {
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(listVersion, "listVersion");
        Objects.requireNonNull(ruleVersion, "ruleVersion");
        Objects.requireNonNull(modelVersion, "modelVersion");
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(prevHash, "prevHash");
        Objects.requireNonNull(hash, "hash");
    }

    /** The next entry after {@code previous} (or the first, when {@code previous} is null), with its hash. */
    public static AuditEntry next(AuditEntry previous, NewAuditEntry e) {
        long seq = previous == null ? 1 : previous.seq() + 1;
        String prevHash = previous == null ? GENESIS : previous.hash();
        var unsealed = new AuditEntry(
                seq,
                e.eventType(),
                e.actor(),
                e.at(),
                e.listVersion(),
                e.ruleVersion(),
                e.modelVersion(),
                e.payload(),
                prevHash,
                "");
        return new AuditEntry(
                seq,
                e.eventType(),
                e.actor(),
                e.at(),
                e.listVersion(),
                e.ruleVersion(),
                e.modelVersion(),
                e.payload(),
                prevHash,
                unsealed.computeHash());
    }

    /**
     * Every column except {@code hash}, in a fixed order, one per line. Text values are escaped so
     * a value can't pretend to be two fields: "a\nb" and the two values "a", "b" give different
     * forms.
     */
    public String canonicalForm() {
        return String.join(
                String.valueOf(SEPARATOR),
                prevHash,
                Long.toString(seq),
                escape(eventType),
                escape(actor),
                at.toString(),
                escape(listVersion),
                escape(ruleVersion),
                escape(modelVersion),
                escape(payload));
    }

    /** SHA-256 of the canonical form, recomputed from the values as they are now. */
    public String computeHash() {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256").digest(canonicalForm().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 missing from the JDK", e);
        }
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\n", "\\n");
    }
}
