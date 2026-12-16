package com.rased.cases.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.cases.domain.ReviewCase;
import com.rased.intake.api.KnownParty;
import com.rased.intake.api.PaymentDetails;
import com.rased.intake.api.PaymentLookup;
import com.rased.lists.api.ListVersionPublished;
import com.rased.lists.api.ListVersionPublished.AddedEntry;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.ListUpdateHit;
import com.rased.screening.api.ReplayReport;
import com.rased.screening.api.RuleHitDetails;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningRequest;
import com.rased.screening.api.ScreeningRequest.PartyToScreen;
import com.rased.screening.api.ScreeningResult;
import com.rased.shared.ListVersionId;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** US-03 with fakes: which counterparties are re-screened, and what a match opens. */
class ListUpdateRescreenTest {

    private static final Instant NOW = Instant.parse("2026-12-14T08:00:00Z");
    private static final ListVersionId UN_119 = new ListVersionId("UN_CONSOLIDATED", 119);

    private final CaseServiceTest.FakeStore store = new CaseServiceTest.FakeStore();
    private final List<KnownParty> parties = new ArrayList<>();
    private final List<Instant> askedSince = new ArrayList<>();
    private final ListUpdateRescreen rescreen = new ListUpdateRescreen(
            store,
            new PaymentLookup() {
                @Override
                public Optional<PaymentDetails> find(UUID paymentId) {
                    return Optional.empty();
                }

                @Override
                public List<KnownParty> partiesSeenSince(Instant since) {
                    askedSince.add(since);
                    return parties;
                }

                @Override
                public List<PaymentDetails> findMasked(java.util.Collection<UUID> ids) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public java.util.List<com.rased.intake.api.PaymentDetails> findMaskedByParty(String name, int limit) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public java.util.List<com.rased.intake.api.PaymentDetails> findMaskedByAccount(
                        String account, int limit) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public List<UUID> idsMatching(String text, int limit) {
                    throw new UnsupportedOperationException();
                }
            },
            new FakeScreening(),
            new SimpleMeterRegistry(),
            Clock.fixed(NOW, ZoneOffset.UTC),
            Duration.ofDays(90));

    private static ListVersionPublished published(AddedEntry... added) {
        return new ListVersionPublished(UN_119, Optional.of(new ListVersionId("UN_CONSOLIDATED", 118)), List.of(added));
    }

    private static KnownParty party(String name, UUID payment) {
        return new KnownParty(
                name, Optional.empty(), Optional.empty(), payment, "CREDITOR", NOW.minus(Duration.ofDays(7)));
    }

    @Test
    void aPastCounterpartyMatchingANewName_getsACase_onItsLatestPayment() { // AC-US-03.1
        UUID lastWeek = UUID.randomUUID();
        parties.add(party("Acme Trading SARL", lastWeek));
        parties.add(party("Karim Mansour", UUID.randomUUID()));

        int opened = rescreen.onListVersion(
                published(new AddedEntry("QDe.999", List.of("ACME TRADING"), Optional.empty(), List.of())));

        assertThat(opened).isEqualTo(1);
        ReviewCase c = store.cases.getFirst();
        assertThat(c.paymentId()).isEqualTo(lastWeek);
        assertThat(c.holdReasons()).containsExactly("LIST_UPDATE_MATCH");
        assertThat(c.decisionId()).isEmpty();
        assertThat(c.listMatch()).contains(new ReviewCase.ListMatch("UN_CONSOLIDATED#119", "QDe.999", "CREDITOR"));
        assertThat(c.riskScore()).isEqualByComparingTo("0.91");
        assertThat(askedSince).containsExactly(NOW.minus(Duration.ofDays(90)));
    }

    @Test
    void noNewNames_noCases_andNoLookup() { // AC-US-03.2
        parties.add(party("Acme Trading SARL", UUID.randomUUID()));

        assertThat(rescreen.onListVersion(published())).isZero();
        assertThat(store.cases).isEmpty();
        assertThat(askedSince).isEmpty();
    }

    /** "Matches" a party whose name starts with the added name, ignoring case. */
    private static final class FakeScreening implements ScreeningApi {
        @Override
        public com.rased.screening.api.DecisionStats stats(java.time.Instant from, java.time.Instant to) {
            throw new UnsupportedOperationException();
        }

        @Override
        public com.rased.screening.api.DecisionQuery.Page decisions(com.rased.screening.api.DecisionQuery query) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ListUpdateHit> matchNewNames(PartyToScreen party, ListVersionPublished published) {
            return published.added().stream()
                    .filter(e -> party.name().toUpperCase().startsWith(e.names().getFirst()))
                    .map(e -> new ListUpdateHit(
                            published.versionId().toString(), e.entryRef(), "acme trading", new BigDecimal("0.91")))
                    .toList();
        }

        @Override
        public ScreeningResult screen(ScreeningRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ScreeningResult> decision(UUID decisionId) {
            return Optional.empty();
        }

        @Override
        public ReplayReport replay(UUID decisionId, PartyToScreen debtor, PartyToScreen creditor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ScreeningResult> decisionFor(UUID paymentId) {
            return Optional.empty();
        }

        @Override
        public List<EvidenceDetails> evidenceFor(UUID paymentId) {
            return List.of();
        }

        @Override
        public List<RuleHitDetails> ruleHitsFor(UUID paymentId) {
            return List.of();
        }
    }
}
