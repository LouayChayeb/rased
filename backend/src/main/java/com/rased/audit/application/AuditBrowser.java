package com.rased.audit.application;

import com.rased.audit.domain.AuditEntry;
import com.rased.audit.port.AuditStore;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Reads the audit chain for the Audit Trail screen, newest first. Each entry says whether its own
 * hash still matches its content and whether it still points at the entry before it, so a changed
 * row shows on the page where it is. The full check of the whole chain stays {@link ChainVerifier}.
 */
@Service
public class AuditBrowser {

    public static final int MAX_SIZE = 200;

    private final AuditStore store;

    public AuditBrowser(AuditStore store) {
        this.store = store;
    }

    /**
     * @param hashMatches the stored hash equals the hash of the entry's content
     * @param linked the entry's previous hash equals the stored hash of the entry before it (the
     *     genesis value for the first entry)
     */
    public record Row(AuditEntry entry, boolean hashMatches, boolean linked) {}

    /** {@code nextBefore} is the seq to ask with for the next (older) page; empty at the end. */
    public record Page(List<Row> items, long total, Optional<Long> nextBefore) {}

    public Page recent(Optional<Long> beforeSeq, Optional<String> eventType, Optional<String> actor, int size) {
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_SIZE);
        }
        List<Row> rows = store.recent(beforeSeq, eventType, actor, size).stream()
                .map(AuditBrowser::check)
                .toList();
        Optional<Long> next = rows.size() < size || rows.isEmpty()
                ? Optional.empty()
                : Optional.of(rows.getLast().entry().seq());
        return new Page(rows, store.count(eventType, actor), next);
    }

    public List<String> eventTypes() {
        return store.eventTypes();
    }

    static Row check(AuditStore.Linked l) {
        AuditEntry e = l.entry();
        String expectedPrevious =
                e.seq() == 1 ? AuditEntry.GENESIS : l.previousHash().orElse("");
        return new Row(e, e.computeHash().equals(e.hash()), e.prevHash().equals(expectedPrevious));
    }
}
