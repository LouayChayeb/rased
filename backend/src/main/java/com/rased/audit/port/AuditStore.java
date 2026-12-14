package com.rased.audit.port;

import com.rased.audit.domain.AuditEntry;
import com.rased.audit.domain.NewAuditEntry;
import java.util.List;

/** Storage of the audit chain. */
public interface AuditStore {

    /**
     * Adds an entry at the end of the chain. Appends are serialised (one at a time, under a
     * database lock), so the chain never forks. Returns the stored entry.
     */
    AuditEntry append(NewAuditEntry entry);

    /** Up to {@code limit} entries with seq greater than {@code afterSeq}, in seq order. */
    List<AuditEntry> page(long afterSeq, int limit);
}
