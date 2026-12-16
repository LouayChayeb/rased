package com.rased.cases.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import com.rased.intake.api.KnownParty;
import com.rased.intake.api.PaymentDetails;
import com.rased.intake.api.PaymentLookup;
import com.rased.lists.api.ListVersionPublished;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.ListUpdateHit;
import com.rased.screening.api.ReplayReport;
import com.rased.screening.api.RuleHitDetails;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningRequest;
import com.rased.screening.api.ScreeningRequest.PartyToScreen;
import com.rased.screening.api.ScreeningResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LabelExporterTest { // AC-US-12.4, TC-14

    private static final Instant T0 = Instant.parse("2027-03-03T09:00:00Z");

    private final CaseServiceTest.FakeStore cases = new CaseServiceTest.FakeStore();
    private final Map<UUID, PaymentDetails> payments = new HashMap<>();
    private final Map<UUID, List<EvidenceDetails>> evidence = new HashMap<>();
    private final LabelExporter exporter = new LabelExporter(cases, new FakePayments(), new FakeScreening());
    private int minute;

    @Test
    void clearedIsANonMatch_escalatedOrReportedIsAMatch() {
        decided(CaseStatus.CLEARED, "Karim Mansour", "karim mansouri");
        decided(CaseStatus.ESCALATED, "محمد بن علي تستمان", "muhammad bin aly testman");
        decided(CaseStatus.REPORT_DRAFTED, "Omar Exemplar", "omar exemplar");

        assertThat(exporter.labels())
                .containsExactly(
                        new LabelExporter.Label("Karim Mansour", "karim mansouri", false, "analyst_cleared"),
                        new LabelExporter.Label(
                                "محمد بن علي تستمان", "muhammad bin aly testman", true, "analyst_escalated"),
                        new LabelExporter.Label("Omar Exemplar", "omar exemplar", true, "analyst_escalated"));
    }

    @Test
    void casesNotDecidedOnTheNameAlone_areLeftOut() {
        decided(CaseStatus.IN_REVIEW, "Still Open", "still open");
        ReviewCase mixed = decided(CaseStatus.ESCALATED, "Sami Trabelsi", "sami trabelsi");
        cases.cases.set(cases.cases.indexOf(mixed), withReasons(mixed, List.of("SANCTIONS_MATCH", "STRUCTURING")));
        ReviewCase cleared = decided(CaseStatus.CLEARED, "Youssef Gharbi", "youssef gharbi");
        evidence.put(cleared.paymentId(), List.of(evidence("CREDITOR", "youssef gharbi", false)));

        assertThat(exporter.labels()).isEmpty();
    }

    @Test
    void analystsWhoDisagree_giveNoLabel_andRepeatsGiveOne() {
        decided(CaseStatus.CLEARED, "Ali Ben Salah", "ali ben salah");
        decided(CaseStatus.ESCALATED, "Ali Ben Salah", "ali ben salah");
        decided(CaseStatus.CLEARED, "Nour Haddad", "nour haddad");
        decided(CaseStatus.CLEARED, "Nour Haddad", "nour haddad");

        assertThat(exporter.labels()).extracting(LabelExporter.Label::nameA).containsExactly("Nour Haddad");
    }

    @Test
    void csv_hasTheLabelledSetHeader_idsFrom100001_andQuotesEveryName() {
        decided(CaseStatus.CLEARED, "Acme \"Trading\", SARL", "acme trading sarl");
        decided(CaseStatus.ESCALATED, "Mohamed Ben Ali", "mohamed ben ali testman");

        assertThat(exporter.csv())
                .isEqualTo("id,name_a,name_b,label,kind\n"
                        + "100001,\"Acme \"\"Trading\"\", SARL\",\"acme trading sarl\",0,analyst_cleared\n"
                        + "100002,\"Mohamed Ben Ali\",\"mohamed ben ali testman\",1,analyst_escalated\n");
    }

    private ReviewCase decided(CaseStatus status, String creditor, String listName) {
        UUID paymentId = UUID.randomUUID();
        ReviewCase opened = ReviewCase.open(
                UUID.randomUUID(),
                UUID.randomUUID(),
                paymentId,
                new BigDecimal("0.9"),
                List.of("SANCTIONS_MATCH"),
                T0.plusSeconds(60L * minute++));
        ReviewCase c = new ReviewCase(
                opened.id(),
                opened.decisionId(),
                opened.listMatch(),
                paymentId,
                status,
                opened.riskScore(),
                opened.holdReasons(),
                opened.openedAt(),
                0);
        cases.cases.add(c);
        payments.put(paymentId, payment(paymentId, creditor));
        evidence.put(
                paymentId, List.of(evidence("CREDITOR", listName, true), evidence("CREDITOR", "someone else", false)));
        return c;
    }

    private static ReviewCase withReasons(ReviewCase c, List<String> reasons) {
        return new ReviewCase(
                c.id(),
                c.decisionId(),
                c.listMatch(),
                c.paymentId(),
                c.status(),
                c.riskScore(),
                reasons,
                c.openedAt(),
                c.version());
    }

    private static EvidenceDetails evidence(String party, String matchedName, boolean hit) {
        return new EvidenceDetails(
                party,
                "OFAC_SDN#1",
                "900001",
                matchedName,
                List.of(),
                Map.of(),
                new BigDecimal("0.9"),
                List.of(),
                new BigDecimal(hit ? "0.9" : "0.4"),
                hit);
    }

    private static PaymentDetails payment(UUID id, String creditor) {
        return new PaymentDetails(
                id,
                "E2E-1",
                new PaymentDetails.Party(
                        "Karim Debtor", "TN59 •••• 1234", Optional.empty(), "TN", Optional.empty(), Optional.empty()),
                new PaymentDetails.Party(
                        creditor, "FR76 •••• 5678", Optional.empty(), "FR", Optional.empty(), Optional.empty()),
                new BigDecimal("100"),
                "TND",
                Optional.empty(),
                "TRANSFER",
                T0);
    }

    private final class FakePayments implements PaymentLookup {
        @Override
        public java.util.List<com.rased.intake.api.PaymentDetails> findMasked(
                java.util.Collection<java.util.UUID> ids) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<com.rased.intake.api.PaymentDetails> findMaskedByParty(String name, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<com.rased.intake.api.PaymentDetails> findMaskedByAccount(String account, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<java.util.UUID> idsMatching(String text, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<PaymentDetails> find(UUID paymentId) {
            return Optional.ofNullable(payments.get(paymentId));
        }

        @Override
        public List<KnownParty> partiesSeenSince(Instant since) {
            return List.of();
        }
    }

    private final class FakeScreening implements ScreeningApi {
        @Override
        public com.rased.screening.api.DecisionStats stats(java.time.Instant from, java.time.Instant to) {
            throw new UnsupportedOperationException();
        }

        @Override
        public com.rased.screening.api.DecisionQuery.Page decisions(com.rased.screening.api.DecisionQuery query) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<EvidenceDetails> evidenceFor(UUID paymentId) {
            return evidence.getOrDefault(paymentId, List.of());
        }

        @Override
        public ScreeningResult screen(ScreeningRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ScreeningResult> decision(UUID decisionId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ReplayReport replay(UUID decisionId, PartyToScreen debtor, PartyToScreen creditor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ScreeningResult> decisionFor(UUID paymentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<RuleHitDetails> ruleHitsFor(UUID paymentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ListUpdateHit> matchNewNames(PartyToScreen party, ListVersionPublished published) {
            throw new UnsupportedOperationException();
        }
    }
}
