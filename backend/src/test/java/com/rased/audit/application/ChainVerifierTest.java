package com.rased.audit.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.audit.domain.AuditEntry;
import com.rased.audit.domain.ChainCheck;
import com.rased.audit.domain.NewAuditEntry;
import com.rased.audit.port.AuditStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChainVerifierTest {

    /** In-memory chain. */
    static class FakeStore implements AuditStore {
        @Override
        public List<Linked> recent(
                java.util.Optional<Long> beforeSeq,
                java.util.Optional<String> eventType,
                java.util.Optional<String> actor,
                int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long count(java.util.Optional<String> eventType, java.util.Optional<String> actor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<String> eventTypes() {
            throw new UnsupportedOperationException();
        }

        final List<AuditEntry> entries = new ArrayList<>();
        int pagesRead;

        @Override
        public AuditEntry append(NewAuditEntry entry) {
            AuditEntry next = AuditEntry.next(entries.isEmpty() ? null : entries.getLast(), entry);
            entries.add(next);
            return next;
        }

        @Override
        public List<AuditEntry> page(long afterSeq, int limit) {
            pagesRead++;
            return entries.stream().filter(e -> e.seq() > afterSeq).limit(limit).toList();
        }
    }

    static NewAuditEntry event(int n) {
        return new NewAuditEntry("DECISION_MADE", "system", Instant.EPOCH, "l", "r", "m", "{\"n\":" + n + "}");
    }

    @Test
    void longChain_isReadInPages_andFoundValid() {
        var store = new FakeStore();
        for (int i = 1; i <= ChainVerifier.PAGE * 2 + 5; i++) {
            store.append(event(i));
        }

        ChainVerifier.Result result = new ChainVerifier(store).verify();

        assertThat(result.valid()).isTrue();
        assertThat(result.checked()).isEqualTo(ChainVerifier.PAGE * 2 + 5);
        assertThat(result.lastHash()).contains(store.entries.getLast().hash());
        assertThat(store.pagesRead).isEqualTo(3);
    }

    @Test
    void brokenEntry_onALaterPage_isNamed() {
        var store = new FakeStore();
        for (int i = 1; i <= ChainVerifier.PAGE + 10; i++) {
            store.append(event(i));
        }
        int index = ChainVerifier.PAGE + 4; // seq PAGE + 5
        AuditEntry e = store.entries.get(index);
        store.entries.set(
                index,
                new AuditEntry(
                        e.seq(),
                        e.eventType(),
                        "someone-else",
                        e.at(),
                        e.listVersion(),
                        e.ruleVersion(),
                        e.modelVersion(),
                        e.payload(),
                        e.prevHash(),
                        e.hash()));

        ChainVerifier.Result result = new ChainVerifier(store).verify();

        assertThat(result.valid()).isFalse();
        assertThat(result.firstBrokenSeq()).contains((long) ChainVerifier.PAGE + 5);
        assertThat(result.problem()).contains(ChainCheck.Problem.CONTENT_CHANGED);
        assertThat(result.checked()).isEqualTo(ChainVerifier.PAGE + 4);
    }

    @Test
    void emptyChain_isValid() {
        ChainVerifier.Result result = new ChainVerifier(new FakeStore()).verify();

        assertThat(result.valid()).isTrue();
        assertThat(result.checked()).isZero();
        assertThat(result.lastHash()).isEmpty();
    }
}
