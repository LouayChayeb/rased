package com.rased.audit.domain;

import static com.rased.audit.domain.AuditEntryTest.event;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChainCheckTest {

    static List<AuditEntry> chain(int length) {
        var entries = new ArrayList<AuditEntry>();
        AuditEntry previous = null;
        for (int i = 1; i <= length; i++) {
            previous = AuditEntry.next(previous, event("{\"n\":" + i + "}"));
            entries.add(previous);
        }
        return entries;
    }

    static ChainCheck check(List<AuditEntry> entries) {
        var check = new ChainCheck();
        entries.forEach(check::accept);
        return check;
    }

    static AuditEntry withPayload(AuditEntry e, String payload) {
        return new AuditEntry(
                e.seq(),
                e.eventType(),
                e.actor(),
                e.at(),
                e.listVersion(),
                e.ruleVersion(),
                e.modelVersion(),
                payload,
                e.prevHash(),
                e.hash());
    }

    @Test
    void untouchedChain_isValid() {
        ChainCheck check = check(chain(5));

        assertThat(check.firstBreak()).isEmpty();
        assertThat(check.checked()).isEqualTo(5);
        assertThat(check.lastHash()).contains(chain(5).getLast().hash());
    }

    @Test
    void emptyChain_isValid_withoutLastHash() {
        ChainCheck check = check(List.of());

        assertThat(check.firstBreak()).isEmpty();
        assertThat(check.lastHash()).isEmpty();
    }

    @Test
    void editedEntry_isNamed_asContentChanged() {
        var entries = chain(5);
        entries.set(2, withPayload(entries.get(2), "{\"n\":99}"));

        ChainCheck check = check(entries);

        assertThat(check.firstBreak()).contains(new ChainCheck.Break(3, ChainCheck.Problem.CONTENT_CHANGED));
        assertThat(check.checked()).isEqualTo(2);
    }

    @Test
    void editedAndRehashedEntry_isCaught_byTheNextLink() {
        var entries = chain(5);
        AuditEntry edited = withPayload(entries.get(2), "{\"n\":99}");
        entries.set(
                2,
                new AuditEntry(
                        edited.seq(),
                        edited.eventType(),
                        edited.actor(),
                        edited.at(),
                        edited.listVersion(),
                        edited.ruleVersion(),
                        edited.modelVersion(),
                        edited.payload(),
                        edited.prevHash(),
                        edited.computeHash()));

        assertThat(check(entries).firstBreak()).contains(new ChainCheck.Break(4, ChainCheck.Problem.LINK_BROKEN));
    }

    @Test
    void deletedEntry_isNamed_asGap() {
        var entries = chain(5);
        entries.remove(1);

        assertThat(check(entries).firstBreak()).contains(new ChainCheck.Break(2, ChainCheck.Problem.GAP));
    }

    @Test
    void firstEntryNotLinkedToGenesis_isBroken() {
        AuditEntry unsealed = new AuditEntry(1, "X", "system", Instant.EPOCH, "l", "r", "m", "{}", "f".repeat(64), "");
        AuditEntry sealed = new AuditEntry(
                1, "X", "system", Instant.EPOCH, "l", "r", "m", "{}", "f".repeat(64), unsealed.computeHash());

        assertThat(check(List.of(sealed)).firstBreak())
                .contains(new ChainCheck.Break(1, ChainCheck.Problem.LINK_BROKEN));
    }

    @Test
    void checkingStops_atTheFirstBreak() {
        var entries = chain(5);
        entries.set(1, withPayload(entries.get(1), "{}"));
        entries.set(3, withPayload(entries.get(3), "{}"));

        assertThat(check(entries).firstBreak()).contains(new ChainCheck.Break(2, ChainCheck.Problem.CONTENT_CHANGED));
    }
}
