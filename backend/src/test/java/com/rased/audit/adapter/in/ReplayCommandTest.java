package com.rased.audit.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.audit.application.ReplayService;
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
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class ReplayCommandTest {

    private static final UUID DECISION = UUID.fromString("0b6c1f0e-3d7a-4c1e-9f61-6a1f2f3b4c5d");
    private static final UUID PAYMENT = UUID.fromString("7d2f5a90-1c3b-4e8f-a2d4-9b8c7e6f5a41");
    private static final Instant MARCH_3 = Instant.parse("2027-03-03T09:15:00Z");

    private final FakeScreening screening = new FakeScreening();
    private final ByteArrayOutputStream printed = new ByteArrayOutputStream();
    private final ReplayCommand command = new ReplayCommand(
            new ReplayService(screening, new FakePayments()), new PrintStream(printed, true, StandardCharsets.UTF_8));

    @Test
    void identical_printsInputsVersionsEvidenceAndIdentical_exit0() { // AC-US-25.1
        screening.report = report(ReplayReport.Status.IDENTICAL, List.of());

        int exit = command.execute(List.of(DECISION.toString()));

        assertThat(exit).isZero();
        assertThat(text())
                .contains("Replay of decision " + DECISION, "payment " + PAYMENT)
                .contains("creditor:  Muhammad bin Aly TESTMAN (FR76 •••• 5678, FR)")
                .contains("lists:       OFAC_SDN#3, UN_CONSOLIDATED#1", "scoring:     thresholds-v2")
                .contains("VELOCITY: 12 payments in 60 minutes")
                .contains("Original: HOLD [SANCTIONS_MATCH, VELOCITY], risk 0.9248")
                .contains("CREDITOR  OFAC_SDN#3  900001  \"muhammad bin aly testman\"  0.9248  hit");
        assertThat(text().strip()).endsWith("IDENTICAL");
    }

    @Test
    void different_printsTheDifferences_exit1() {
        screening.report = report(ReplayReport.Status.DIFFERENT, List.of("Outcome was HOLD, replay gives PASS."));

        assertThat(command.execute(List.of(DECISION.toString()))).isEqualTo(ReplayCommand.DIFFERENT);
        assertThat(text()).contains("Differences", "Outcome was HOLD, replay gives PASS.");
    }

    @Test
    void unknownDecisionOrBadArguments_exit3() {
        assertThat(command.execute(List.of(UUID.randomUUID().toString()))).isEqualTo(ReplayCommand.USAGE);
        assertThat(command.execute(List.of("not-an-id"))).isEqualTo(ReplayCommand.USAGE);
        assertThat(command.execute(null)).isEqualTo(ReplayCommand.USAGE);
        assertThat(text()).contains("No decision", "Not a decision id: not-an-id", "Usage:");
    }

    @Test
    void startedAsAServer_doesNothing() {
        command.run(new DefaultApplicationArguments("--server.port=8080"));

        assertThat(command.getExitCode()).isZero();
        assertThat(printed.size()).isZero();
    }

    @Test
    void startedAsReplay_runsAndKeepsTheExitCode() {
        screening.report = report(ReplayReport.Status.NOT_REPLAYABLE, List.of());

        command.run(new DefaultApplicationArguments("replay", "--decision=" + DECISION));

        assertThat(command.getExitCode()).isEqualTo(ReplayCommand.NOT_REPLAYABLE);
    }

    private String text() {
        return printed.toString(StandardCharsets.UTF_8);
    }

    private static ReplayReport report(ReplayReport.Status status, List<String> differences) {
        var outcome = new ReplayReport.Outcome(
                "HOLD",
                List.of("SANCTIONS_MATCH", "VELOCITY"),
                new BigDecimal("0.9248"),
                List.of(new ReplayReport.Evidence(
                        "CREDITOR",
                        "OFAC_SDN#3",
                        "900001",
                        "muhammad bin aly testman",
                        new BigDecimal("0.9248"),
                        true)));
        return new ReplayReport(
                status,
                DECISION,
                PAYMENT,
                outcome,
                status == ReplayReport.Status.NOT_REPLAYABLE ? Optional.empty() : Optional.of(outcome),
                List.of("OFAC_SDN#3", "UN_CONSOLIDATED#1"),
                "thresholds-v2",
                "none",
                "rules-v1",
                List.of(new RuleHitDetails("VELOCITY", "12 payments in 60 minutes")),
                differences,
                "Names screened again.");
    }

    private static final class FakeScreening implements ScreeningApi {
        @Override
        public com.rased.screening.api.DecisionStats stats(java.time.Instant from, java.time.Instant to) {
            throw new UnsupportedOperationException();
        }

        @Override
        public com.rased.screening.api.DecisionQuery.Page decisions(com.rased.screening.api.DecisionQuery query) {
            throw new UnsupportedOperationException();
        }

        ReplayReport report;

        @Override
        public Optional<ScreeningResult> decision(UUID decisionId) {
            if (!decisionId.equals(DECISION)) {
                return Optional.empty();
            }
            return Optional.of(new ScreeningResult(
                    DECISION,
                    PAYMENT,
                    ScreeningResult.Outcome.HOLD,
                    List.of("SANCTIONS_MATCH"),
                    new BigDecimal("0.9248"),
                    List.of("OFAC_SDN#3"),
                    "thresholds-v2",
                    "none",
                    "rules-v1",
                    MARCH_3));
        }

        @Override
        public ReplayReport replay(UUID decisionId, PartyToScreen debtor, PartyToScreen creditor) {
            assertThat(creditor.name()).isEqualTo("Muhammad bin Aly TESTMAN");
            return report;
        }

        @Override
        public ScreeningResult screen(ScreeningRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ScreeningResult> decisionFor(UUID paymentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<EvidenceDetails> evidenceFor(UUID paymentId) {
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

    private static final class FakePayments implements PaymentLookup {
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
            return Optional.of(new PaymentDetails(
                    PAYMENT,
                    "E2E-1",
                    new PaymentDetails.Party(
                            "Karim Mansour",
                            "TN59 •••• 1234",
                            Optional.empty(),
                            "TN",
                            Optional.empty(),
                            Optional.empty()),
                    new PaymentDetails.Party(
                            "Muhammad bin Aly TESTMAN",
                            "FR76 •••• 5678",
                            Optional.empty(),
                            "FR",
                            Optional.empty(),
                            Optional.empty()),
                    new BigDecimal("100.0000"),
                    "TND",
                    Optional.empty(),
                    "TRANSFER",
                    MARCH_3));
        }

        @Override
        public List<KnownParty> partiesSeenSince(Instant since) {
            return List.of();
        }
    }
}
