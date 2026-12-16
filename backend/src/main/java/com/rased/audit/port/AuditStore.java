package com.rased.audit.port;

import com.rased.audit.domain.AuditEntry;
import com.rased.audit.domain.NewAuditEntry;
import java.util.List;
import java.util.Optional;

/** Storage of the audit chain. */
public interface AuditStore {

    /**
     * Adds an entry at the end of the chain. Appends are serialised (one at a time, under a
     * database lock), so the chain never forks. Returns the stored entry.
     */
    AuditEntry append(NewAuditEntry entry);

    /** Up to {@code limit} entries with seq greater than {@code afterSeq}, in seq order. */
    List<AuditEntry> page(long afterSeq, int limit);

    /**
     * Up to {@code limit} entries before {@code beforeSeq} (all when empty), newest first, of this
     * event type and actor when given, each with the hash actually stored on the entry before it
     * in the chain (empty for the first entry, or if that entry is missing).
     */
    List<Linked> recent(Optional<Long> beforeSeq, Optional<String> eventType, Optional<String> actor, int limit);

    /** How many entries have this event type and actor (each optional). */
    long count(Optional<String> eventType, Optional<String> actor);

    /** Every event type in the chain, sorted. */
    List<String> eventTypes();

    /** An entry and the stored hash of entry {@code seq - 1}. */
    record Linked(AuditEntry entry, Optional<String> previousHash) {}
}
