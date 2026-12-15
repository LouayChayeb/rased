package com.rased.screening.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.lists.api.ListVersionPublished;
import com.rased.lists.api.ListVersionPublished.AddedEntry;
import com.rased.lists.api.PublishedListVersion;
import com.rased.monitoring.api.MonitoringApi;
import com.rased.monitoring.api.MonitoringResult;
import com.rased.monitoring.api.PaymentActivity;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.RuleHitDetails;
import com.rased.screening.api.ScreeningRequest;
import com.rased.screening.api.ScreeningRequest.PartyToScreen;
import com.rased.screening.api.ScreeningResult;
import com.rased.screening.domain.Candidate;
import com.rased.screening.domain.Decision;
import com.rased.screening.domain.HoldReason;
import com.rased.screening.domain.MatchScorer;
import com.rased.screening.domain.Matcher;
import com.rased.screening.domain.ScoringRules;
import com.rased.screening.port.CandidateSearch;
import com.rased.screening.port.DecisionStore;
import com.rased.shared.ListVersionId;
import com.rased.shared.name.NameNormalizer;
import com.rased.shared.name.NormalizedName;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class ScreeningServiceTest {

    private static final ListVersionId OFAC = new ListVersionId("OFAC_SDN", 3);
    private static final PublishedListVersion PUBLISHED = new PublishedListVersion(OFAC, "list-entries-ofac_sdn-v3");
    private static final Instant NOW = Instant.parse("2026-03-03T09:15:00Z");

    private final NameNormalizer normalizer = new NameNormalizer();
    private final List<PublishedListVersion> published = new ArrayList<>(List.of(PUBLISHED));
    private final FakeSearch search = new FakeSearch();
    private final FakeStore store = new FakeStore();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final List<Object> events = new ArrayList<>();
    private final FakeMonitoring monitoring = new FakeMonitoring();
    private final ScreeningService service = new ScreeningService(
            () -> List.copyOf(published),
            monitoring,
            search,
            new MatchScorer(new ScoringRules(
                    "thresholds-test",
                    Map.of(Matcher.TOKEN_SET, 0.0, Matcher.JARO_WINKLER, 0.6, Matcher.PHONETIC, 0.4),
                    0.66,
                    1,
                    0.15,
                    0.05)),
            store,
            Clock.fixed(NOW, ZoneOffset.UTC),
            meters,
            TransactionOperations.withoutTransaction(),
            events::add);

    private static ScreeningRequest request(String debtor, String creditor) {
        return new ScreeningRequest(
                UUID.randomUUID(),
                PartyToScreen.named(debtor),
                PartyToScreen.named(creditor),
                new ScreeningRequest.Activity("customer:C-1", new BigDecimal("4900"), "TND", "TN", NOW));
    }

    @Test
    void behaviourRuleHit_holdsWithItsReason_andKeepsTheDetail() { // AC-US-18.1, AC-US-18.4
        monitoring.result = new MonitoringResult(
                "rules-v1", List.of(new MonitoringResult.RuleHit("STRUCTURING", "3 payments just under the limit")));

        ScreeningRequest request = request("Amira Ben Salah", "Sami Trabelsi");
        ScreeningResult result = service.screen(request);

        assertThat(result.outcome()).isEqualTo(ScreeningResult.Outcome.HOLD);
        assertThat(result.holdReasons()).containsExactly("STRUCTURING");
        assertThat(result.monitoringVersion()).isEqualTo("rules-v1");
        assertThat(result.riskScore()).isEqualByComparingTo("0.6");
        assertThat(store.saved.get(request.paymentId()).evidence().ruleHits())
                .extracting(r -> r.detail())
                .containsExactly("3 payments just under the limit");
        assertThat(monitoring.seen).singleElement().satisfies(a -> {
            assertThat(a.paymentId()).isEqualTo(request.paymentId());
            assertThat(a.customer()).isEqualTo("customer:C-1");
            assertThat(a.creditorCountry()).isEqualTo("TN");
        });
    }

    @Test
    void anomalyHit_holdsWithAnomaly_andRecordsTheModelVersion() { // AC-US-19.1
        monitoring.result = new MonitoringResult(
                "rules-v1",
                "anomaly-iforest-1.0.0+seed42",
                List.of(new MonitoringResult.RuleHit("ANOMALY", "anomaly score 0.998")));

        ScreeningResult result = service.screen(request("Amira Ben Salah", "Sami Trabelsi"));

        assertThat(result.holdReasons()).containsExactly("ANOMALY");
        assertThat(result.modelVersion()).isEqualTo("anomaly-iforest-1.0.0+seed42");
    }

    @Test
    void behaviourRulesDown_holdsAsUnavailable() { // ADR-0003
        monitoring.failure = new IllegalStateException("redis down");

        ScreeningResult result = service.screen(request("Amira Ben Salah", "Sami Trabelsi"));

        assertThat(result.holdReasons()).containsExactly("SCREENING_UNAVAILABLE");
        assertThat(result.monitoringVersion()).isEqualTo("none");
    }

    @Test
    void noRuleHit_passRecordsTheRulesVersion() {
        ScreeningResult result = service.screen(request("Amira Ben Salah", "Sami Trabelsi"));

        assertThat(result.outcome()).isEqualTo(ScreeningResult.Outcome.PASS);
        assertThat(result.monitoringVersion()).isEqualTo("rules-v1");
    }

    static final class FakeMonitoring implements MonitoringApi {
        MonitoringResult result = new MonitoringResult("rules-v1", List.of());
        RuntimeException failure;
        final List<PaymentActivity> seen = new ArrayList<>();

        @Override
        public MonitoringResult evaluate(PaymentActivity activity) {
            seen.add(activity);
            if (failure != null) {
                throw failure;
            }
            return result;
        }
    }

    @Test
    void matchNewNames_findsAPartyInTheAddedNames_only() { // FR-LST-04
        var published = new ListVersionPublished(
                new ListVersionId("UN_CONSOLIDATED", 119),
                Optional.of(new ListVersionId("UN_CONSOLIDATED", 118)),
                List.of(
                        new AddedEntry("QDe.999", List.of("ACME TRADING"), Optional.empty(), List.of()),
                        new AddedEntry("QDi.500", List.of("Zhang Wei"), Optional.empty(), List.of())));

        var hits = service.matchNewNames(PartyToScreen.named("Acme Trading"), published);

        assertThat(hits).singleElement().satisfies(h -> {
            assertThat(h.listVersion()).isEqualTo("UN_CONSOLIDATED#119");
            assertThat(h.entryRef()).isEqualTo("QDe.999");
        });
        assertThat(service.matchNewNames(PartyToScreen.named("Karim Mansour"), published))
                .isEmpty();
        assertThat(store.saved).isEmpty();
    }

    @Test
    void matchNewNames_withNothingAdded_findsNothing() { // AC-US-03.2
        var published =
                new ListVersionPublished(new ListVersionId("UN_CONSOLIDATED", 119), Optional.empty(), List.of());

        assertThat(service.matchNewNames(PartyToScreen.named("Acme Trading"), published))
                .isEmpty();
    }

    @Test
    void listedCreditor_isHeld_andTheDecisionIsStoredWithVersions() {
        search.entries.add(candidate("900001", "Mohamed Ben Ali Testman"));

        ScreeningResult result = service.screen(request("Karim Mansour", "Muhammad bin Aly TESTMAN"));

        assertThat(result.outcome()).isEqualTo(ScreeningResult.Outcome.HOLD);
        assertThat(result.holdReasons()).containsExactly("SANCTIONS_MATCH");
        assertThat(result.listVersions()).containsExactly("OFAC_SDN#3");
        assertThat(result.ruleVersion()).isEqualTo("thresholds-test");
        assertThat(result.modelVersion()).isEqualTo("none");
        assertThat(result.decidedAt()).isEqualTo(NOW);
        assertThat(store.saved).containsKey(result.paymentId());
        assertThat(store.saved.get(result.paymentId()).evidence().nameHits())
                .anySatisfy(h -> assertThat(h.hit().entryRef()).isEqualTo("900001"));
        assertThat(meters.counter("rased.screening.decisions", "outcome", "HOLD")
                        .count())
                .isEqualTo(1);
    }

    @Test
    void samePaymentTwice_isScreenedOnce_andAnsweredIdentically() { // FR-INT-03
        search.entries.add(candidate("900001", "Mohamed Ben Ali Testman"));
        ScreeningRequest request = request("Karim Mansour", "Muhammad bin Aly TESTMAN");

        ScreeningResult first = service.screen(request);
        ScreeningResult second = service.screen(request);

        assertThat(second).isEqualTo(first);
        assertThat(events).as("one event per decision").hasSize(1);
        assertThat(search.calls).isEqualTo(2); // two parties, searched once
        assertThat(meters.counter("rased.screening.decisions", "outcome", "HOLD")
                        .count())
                .isEqualTo(1);
    }

    @Test
    void unlistedNames_pass() {
        search.entries.add(candidate("900001", "Mohamed Ben Ali Testman"));

        ScreeningResult result = service.screen(request("Karim Mansour", "Youssef Gharbi"));

        assertThat(result.outcome()).isEqualTo(ScreeningResult.Outcome.PASS);
        assertThat(result.holdReasons()).isEmpty();
    }

    @Test
    void searchFailure_isHeld_neverPassed() { // fail closed (AC-US-11.1 basis; timeouts come in US-11)
        search.fail = true;

        ScreeningResult result = service.screen(request("Karim Mansour", "Youssef Gharbi"));

        assertThat(result.outcome()).isEqualTo(ScreeningResult.Outcome.HOLD);
        assertThat(result.holdReasons()).containsExactly(HoldReason.SCREENING_UNAVAILABLE.name());
        assertThat(result.listVersions()).containsExactly("OFAC_SDN#3");
        assertThat(store.saved).hasSize(1);
    }

    @Test
    void noPublishedList_isHeld() {
        published.clear();

        ScreeningResult result = service.screen(request("Karim Mansour", "Youssef Gharbi"));

        assertThat(result.holdReasons()).containsExactly("SCREENING_UNAVAILABLE");
        assertThat(search.calls).isZero();
    }

    @Test
    void nameWithNoRealTokens_isNotSearched() {
        service.screen(request("Dr.", "Youssef Gharbi"));

        assertThat(search.calls).isEqualTo(1);
    }

    private Candidate candidate(String ref, String name) {
        return new Candidate(OFAC, ref, List.of(normalizer.normalize(name)), Optional.empty(), Set.of());
    }

    private static final class FakeSearch implements CandidateSearch {
        final List<Candidate> entries = new ArrayList<>();
        boolean fail;
        int calls;

        @Override
        public List<Candidate> search(NormalizedName name, List<PublishedListVersion> versions, int limit) {
            calls++;
            if (fail) {
                throw new IllegalStateException("Elasticsearch unavailable");
            }
            return entries;
        }
    }

    private static final class FakeStore implements DecisionStore {

        @Override
        public List<EvidenceDetails> evidenceForPayment(UUID paymentId) {
            return List.of();
        }

        @Override
        public List<RuleHitDetails> ruleHitsForPayment(UUID paymentId) {
            return List.of();
        }

        final Map<UUID, Decision> saved = new HashMap<>();
        final Map<UUID, ScreeningResult> results = new HashMap<>();

        @Override
        public boolean save(UUID decisionId, UUID paymentId, Decision decision, Instant decidedAt) {
            if (saved.containsKey(paymentId)) {
                return false;
            }
            saved.put(paymentId, decision);
            List<String> reasons = decision instanceof Decision.Hold h
                    ? h.reasons().stream().map(Enum::name).toList()
                    : List.of();
            results.put(
                    paymentId,
                    new ScreeningResult(
                            decisionId,
                            paymentId,
                            decision instanceof Decision.Hold
                                    ? ScreeningResult.Outcome.HOLD
                                    : ScreeningResult.Outcome.PASS,
                            reasons,
                            decision.riskScore(),
                            decision.versions().lists().stream()
                                    .map(Object::toString)
                                    .toList(),
                            decision.versions().rules(),
                            decision.versions().model(),
                            decision.versions().monitoring(),
                            decidedAt));
            return true;
        }

        @Override
        public Optional<ScreeningResult> findByPayment(UUID paymentId) {
            return Optional.ofNullable(results.get(paymentId));
        }
    }
}
