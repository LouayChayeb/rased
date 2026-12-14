package com.rased.audit.domain;

import java.util.Optional;

/**
 * Checks the chain one entry at a time, in order (FR-AUD-02). Pure: give it the entries from
 * seq 1 upwards; it remembers the previous one. The first problem is reported and checking stops,
 * because after a break every later entry is suspect anyway.
 */
public final class ChainCheck {

    private AuditEntry previous;
    private long checked;
    private Break firstBreak;

    /** Why an entry fails. */
    public enum Problem {
        /** Its stored hash is not the hash of its own values: a value was edited. */
        CONTENT_CHANGED,
        /** Its prevHash is not the previous entry's hash: an entry was replaced or re-hashed. */
        LINK_BROKEN,
        /** Its seq is not previous + 1: entries were deleted (or inserted out of order). */
        GAP
    }

    /** The first entry found broken. */
    public record Break(long seq, Problem problem) {}

    /** Checks the next entry; returns false once a break has been found. */
    public boolean accept(AuditEntry entry) {
        if (firstBreak != null) {
            return false;
        }
        long expectedSeq = previous == null ? 1 : previous.seq() + 1;
        String expectedPrev = previous == null ? AuditEntry.GENESIS : previous.hash();
        if (entry.seq() != expectedSeq) {
            firstBreak = new Break(expectedSeq, Problem.GAP);
        } else if (!entry.hash().equals(entry.computeHash())) {
            firstBreak = new Break(entry.seq(), Problem.CONTENT_CHANGED);
        } else if (!entry.prevHash().equals(expectedPrev)) {
            firstBreak = new Break(entry.seq(), Problem.LINK_BROKEN);
        }
        if (firstBreak != null) {
            return false;
        }
        previous = entry;
        checked++;
        return true;
    }

    public long checked() {
        return checked;
    }

    public Optional<Break> firstBreak() {
        return Optional.ofNullable(firstBreak);
    }

    /** Hash of the last good entry: worth publishing outside the database (ADR-0009 hardening). */
    public Optional<String> lastHash() {
        return Optional.ofNullable(previous).map(AuditEntry::hash);
    }
}
