package com.rased.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class AuditEntryTest {

    static NewAuditEntry event(String payload) {
        return new NewAuditEntry(
                "DECISION_MADE",
                "system",
                Instant.parse("2026-12-14T10:15:30.123456Z"),
                "OFAC_SDN#1",
                "thresholds-v2",
                "none",
                payload);
    }

    @Test
    void firstEntry_startsFromGenesis_withSeqOne() {
        AuditEntry first = AuditEntry.next(null, event("{\"a\":1}"));

        assertThat(first.seq()).isEqualTo(1);
        assertThat(first.prevHash()).isEqualTo(AuditEntry.GENESIS).hasSize(64);
        assertThat(first.hash()).hasSize(64).matches("[0-9a-f]+").isEqualTo(first.computeHash());
    }

    @Test
    void nextEntry_pointsAtThePreviousHash() {
        AuditEntry first = AuditEntry.next(null, event("{\"a\":1}"));
        AuditEntry second = AuditEntry.next(first, event("{\"a\":2}"));

        assertThat(second.seq()).isEqualTo(2);
        assertThat(second.prevHash()).isEqualTo(first.hash());
        assertThat(second.hash()).isNotEqualTo(first.hash());
    }

    @Test
    void hash_isStable_forTheSameValues() {
        assertThat(AuditEntry.next(null, event("{}")).hash())
                .isEqualTo(AuditEntry.next(null, event("{}")).hash());
    }

    @Test
    void anyChangedValue_changesTheHash() {
        AuditEntry e = AuditEntry.next(null, event("{\"outcome\":\"HOLD\"}"));
        AuditEntry edited = new AuditEntry(
                e.seq(),
                e.eventType(),
                e.actor(),
                e.at(),
                e.listVersion(),
                e.ruleVersion(),
                e.modelVersion(),
                "{\"outcome\":\"PASS\"}",
                e.prevHash(),
                e.hash());

        assertThat(edited.computeHash()).isNotEqualTo(e.hash());
    }

    @Test
    void aValueContainingTheSeparator_cannotPassForTwoFields() {
        var a = new NewAuditEntry("X", "a\nb", Instant.EPOCH, "l", "r", "m", "{}");
        var b = new NewAuditEntry("X", "a", Instant.EPOCH, "l", "r", "m", "{}");

        assertThat(AuditEntry.next(null, a).canonicalForm())
                .isNotEqualTo(AuditEntry.next(null, b).canonicalForm())
                .contains("a\\nb");
    }
}
