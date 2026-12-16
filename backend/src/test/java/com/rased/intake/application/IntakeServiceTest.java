package com.rased.intake.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.intake.api.KnownParty;
import com.rased.intake.api.PaymentDetails;
import com.rased.intake.domain.AccountMask;
import com.rased.intake.domain.Payment;
import com.rased.intake.domain.PaymentDraft;
import com.rased.intake.domain.PaymentDraft.MoneyDraft;
import com.rased.intake.domain.PaymentParty;
import com.rased.intake.domain.PaymentValidatorTest;
import com.rased.intake.port.PaymentStore;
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
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** TC-07 (AC-US-07.1, AC-US-07.2) and TC-08 at service level. */
class IntakeServiceTest {

    private final FakeStore store = new FakeStore();
    private final FakeScreening screening = new FakeScreening();
    private final IntakeService service =
            new IntakeService(store, screening, Clock.fixed(Instant.parse("2026-03-03T09:15:00Z"), ZoneOffset.UTC));

    @Test
    void samePaymentFiveTimes_isScreenedOnce_andAnsweredIdentically() { // AC-US-07.1
        var answers = new ArrayList<ScreeningResult>();
        for (int i = 0; i < 5; i++) {
            answers.add(service.submit("key-00000001", PaymentValidatorTest.valid()));
        }

        assertThat(answers).allSatisfy(a -> assertThat(a).isEqualTo(answers.getFirst()));
        assertThat(store.byKey).hasSize(1);
        assertThat(screening.decisions).hasSize(1);
    }

    @Test
    void sameKey_differentPayment_isRefused() { // AC-US-07.2
        service.submit("key-00000002", PaymentValidatorTest.valid());
        PaymentDraft d = PaymentValidatorTest.valid();
        PaymentDraft changed = new PaymentDraft(
                d.endToEndId(),
                d.debtor(),
                d.creditor(),
                new MoneyDraft("9900.000", "TND"),
                d.remittanceInformation(),
                d.channel(),
                d.requestedExecutionDate());

        assertThatThrownBy(() -> service.submit("key-00000002", changed))
                .isInstanceOf(IdempotencyKeyReusedException.class);
        assertThat(screening.decisions).hasSize(1);
    }

    @Test
    void invalidPayment_isNeitherStoredNorScreened() { // AC-US-05.2
        PaymentDraft d = PaymentValidatorTest.valid();
        PaymentDraft invalid = new PaymentDraft(
                d.endToEndId(),
                d.debtor(),
                d.creditor(),
                new MoneyDraft("-1", "TND"),
                d.remittanceInformation(),
                d.channel(),
                d.requestedExecutionDate());

        assertThatThrownBy(() -> service.submit("key-00000003", invalid)).isInstanceOf(InvalidPaymentException.class);
        assertThat(store.byKey).isEmpty();
        assertThat(screening.decisions).isEmpty();
    }

    @Test
    void storedButNotScreened_isScreenedOnRetry() { // crash between storing the payment and screening it
        Payment first = new com.rased.intake.domain.PaymentValidator()
                .toPayment(PaymentValidatorTest.valid(), UUID.randomUUID(), "key-00000004", Instant.EPOCH);
        store.insert(first);

        ScreeningResult answer = service.submit("key-00000004", PaymentValidatorTest.valid());

        assertThat(answer.paymentId()).isEqualTo(first.id());
        assertThat(screening.requests.getFirst().creditor().name()).isEqualTo("Acme Trading SARL");
    }

    private static final class FakeStore implements PaymentStore {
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
        public List<KnownParty> partiesSeenSince(Instant since) {
            return List.of();
        }

        final Map<String, StoredPayment> byKey = new HashMap<>();

        @Override
        public boolean insert(Payment p) {
            if (byKey.containsKey(p.idempotencyKey())) {
                return false;
            }
            byKey.put(
                    p.idempotencyKey(),
                    new StoredPayment(p.id(), p.bodyHash(), masked(p.debtor()), masked(p.creditor())));
            return true;
        }

        @Override
        public Optional<StoredPayment> findByKey(String key) {
            return Optional.ofNullable(byKey.get(key));
        }

        @Override
        public Optional<PaymentDetails> findDetails(UUID paymentId) {
            return Optional.empty();
        }

        private static PaymentParty masked(PaymentParty p) {
            return new PaymentParty(
                    p.name(),
                    AccountMask.mask(p.account()),
                    p.country(),
                    p.customerId(),
                    p.birthYear(),
                    p.nationality());
        }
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

        @Override
        public List<ListUpdateHit> matchNewNames(ScreeningRequest.PartyToScreen party, ListVersionPublished published) {
            return List.of();
        }

        @Override
        public List<EvidenceDetails> evidenceFor(UUID paymentId) {
            return List.of();
        }

        @Override
        public List<RuleHitDetails> ruleHitsFor(UUID paymentId) {
            return List.of();
        }

        final Map<UUID, ScreeningResult> decisions = new HashMap<>();
        final List<ScreeningRequest> requests = new ArrayList<>();

        @Override
        public ScreeningResult screen(ScreeningRequest request) {
            requests.add(request);
            return decisions.computeIfAbsent(
                    request.paymentId(),
                    id -> new ScreeningResult(
                            UUID.randomUUID(),
                            id,
                            ScreeningResult.Outcome.PASS,
                            List.of(),
                            new BigDecimal("0.1200"),
                            List.of("OFAC_SDN#1"),
                            "thresholds-v2",
                            "none",
                            "rules-v1",
                            Instant.parse("2026-03-03T09:15:00Z")));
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
            return Optional.ofNullable(decisions.get(paymentId));
        }
    }
}
