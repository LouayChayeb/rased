package com.rased.screening.application;

import com.rased.lists.api.ListVersionPublished;
import com.rased.lists.api.ListVersionPublished.AddedEntry;
import com.rased.lists.api.ListsApi;
import com.rased.lists.api.PublishedListVersion;
import com.rased.monitoring.api.MonitoringApi;
import com.rased.monitoring.api.MonitoringResult;
import com.rased.monitoring.api.PaymentActivity;
import com.rased.screening.api.DecisionMade;
import com.rased.screening.api.DecisionQuery;
import com.rased.screening.api.DecisionStats;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.ListUpdateHit;
import com.rased.screening.api.ReplayReport;
import com.rased.screening.api.RuleHitDetails;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningRequest;
import com.rased.screening.api.ScreeningRequest.PartyToScreen;
import com.rased.screening.api.ScreeningResult;
import com.rased.screening.domain.Candidate;
import com.rased.screening.domain.Decision;
import com.rased.screening.domain.DecisionEngine;
import com.rased.screening.domain.Evidence;
import com.rased.screening.domain.HoldReason;
import com.rased.screening.domain.MatchScorer;
import com.rased.screening.domain.NameHit;
import com.rased.screening.domain.Party;
import com.rased.screening.domain.PartyRole;
import com.rased.screening.domain.Versions;
import com.rased.screening.port.CandidateSearch;
import com.rased.screening.port.DecisionStore;
import com.rased.shared.Ids;
import com.rased.shared.ListVersionId;
import com.rased.shared.name.NameNormalizer;
import com.rased.shared.name.NormalizedName;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Screens one payment (US-10): behaviour rules (US-18) → current list versions → candidates per
 * party → scores → decision → stored with its evidence and versions.
 *
 * <p>If anything before the decision fails (Redis, lists unreadable, Elasticsearch down), the payment is
 * held with {@code SCREENING_UNAVAILABLE} (fail closed, ADR-0003). Timeouts and circuit breakers
 * around the calls come with US-11. Logs never contain names (NFR-SEC).
 */
@Service
public class ScreeningService implements ScreeningApi {

    /** Candidates fetched per party; the scorer decides which of them are hits. */
    static final int CANDIDATE_LIMIT = 20;

    private static final Logger LOG = LoggerFactory.getLogger(ScreeningService.class);

    private final ListsApi lists;
    private final MonitoringApi monitoring;
    private final CandidateSearch search;
    private final MatchScorer scorer;
    private final DecisionEngine engine = new DecisionEngine();
    private final DecisionStore store;
    private final Clock clock;
    private final MeterRegistry meters;
    private final TransactionOperations tx;
    private final ApplicationEventPublisher events;
    private final NameNormalizer normalizer = new NameNormalizer();

    public ScreeningService(
            ListsApi lists,
            MonitoringApi monitoring,
            CandidateSearch search,
            MatchScorer scorer,
            DecisionStore store,
            Clock clock,
            MeterRegistry meters,
            TransactionOperations tx,
            ApplicationEventPublisher events) {
        this.lists = lists;
        this.monitoring = monitoring;
        this.search = search;
        this.scorer = scorer;
        this.store = store;
        this.clock = clock;
        this.meters = meters;
        this.tx = tx;
        this.events = events;
    }

    /**
     * Idempotent per payment: if the payment already has a decision, that decision is returned and
     * nothing is screened again (FR-INT-03). The answer is always read back from the database, so
     * a first answer and a retry are identical to the last digit.
     */
    @Override
    public ScreeningResult screen(ScreeningRequest request) {
        Optional<ScreeningResult> existing = store.findByPayment(request.paymentId());
        if (existing.isPresent()) {
            return existing.get();
        }
        Decision decision = decide(request);
        // PostgreSQL keeps microseconds; truncating here keeps the stored and returned time equal.
        Instant decidedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        UUID decisionId = Ids.newId();
        // The decision and its event are saved in one transaction: Spring Modulith stores the event
        // with the decision, so the audit log gets every decision even if the app stops right after.
        Boolean saved = tx.execute(status -> {
            boolean stored = store.save(decisionId, request.paymentId(), decision, decidedAt);
            if (stored) {
                events.publishEvent(event(decisionId, request.paymentId(), decision, decidedAt));
            }
            return stored;
        });
        if (Boolean.TRUE.equals(saved)) {
            meters.counter(
                            "rased.screening.decisions",
                            "outcome",
                            outcome(decision).name())
                    .increment();
            // One count per reason, for the "why are payments held" panels and the fail-closed
            // alert (SCREENING_UNAVAILABLE). A payment held for two reasons counts in both.
            if (decision instanceof Decision.Hold hold) {
                hold.reasons()
                        .forEach(reason -> meters.counter("rased.screening.holds", "reason", reason.name())
                                .increment());
            }
        }
        return store.findByPayment(request.paymentId())
                .orElseThrow(() -> new IllegalStateException("decision for " + request.paymentId() + " not stored"));
    }

    @Override
    public Optional<ScreeningResult> decision(UUID decisionId) {
        return store.findByDecision(decisionId);
    }

    @Override
    public ReplayReport replay(UUID decisionId, PartyToScreen debtor, PartyToScreen creditor) {
        ScreeningResult stored = store.findByDecision(decisionId)
                .orElseThrow(() -> new IllegalArgumentException("unknown decision " + decisionId));
        List<RuleHitDetails> ruleHits = store.ruleHitsForPayment(stored.paymentId());
        var original = new ReplayReport.Outcome(
                stored.outcome().name(),
                stored.holdReasons(),
                stored.riskScore(),
                store.evidenceForPayment(stored.paymentId()).stream()
                        .map(e -> new ReplayReport.Evidence(
                                e.party(), e.listVersion(), e.entryRef(), e.matchedName(), e.finalScore(), e.hit()))
                        .toList());

        String notReplayable = null;
        if (stored.holdReasons().contains(HoldReason.SCREENING_UNAVAILABLE.name())) {
            notReplayable = "Held because screening could not run at the time (fail closed, ADR-0003): there is"
                    + " no name check to repeat.";
        } else if (!stored.ruleVersion().equals(scorer.rules().version())) {
            notReplayable = "The decision used scoring rules " + stored.ruleVersion() + "; this build has "
                    + scorer.rules().version() + ". Run the replay from a build of that version.";
        }
        if (notReplayable != null) {
            return report(
                    ReplayReport.Status.NOT_REPLAYABLE,
                    stored,
                    original,
                    Optional.empty(),
                    ruleHits,
                    List.of(),
                    notReplayable);
        }

        List<PublishedListVersion> lists = this.lists.versions(
                stored.listVersions().stream().map(ListVersionId::parse).toList());
        var versions = new Versions(
                lists.stream().map(PublishedListVersion::id).toList(),
                stored.ruleVersion(),
                stored.modelVersion(),
                stored.monitoringVersion());
        var scored = new EnumMap<PartyRole, List<NameHit>>(PartyRole.class);
        scored.put(PartyRole.DEBTOR, score(debtor, lists));
        scored.put(PartyRole.CREDITOR, score(creditor, lists));
        List<Evidence.RuleHit> storedRuleHits = ruleHits.stream()
                .map(h -> new Evidence.RuleHit(HoldReason.valueOf(h.rule()), h.detail()))
                .toList();
        Decision decision = engine.decide(scored, storedRuleHits, versions);
        var replayed = new ReplayReport.Outcome(
                outcome(decision).name(),
                switch (decision) {
                    case Decision.Pass p -> List.of();
                    case Decision.Hold h -> h.reasons().stream().map(Enum::name).toList();
                },
                decision.riskScore(),
                decision.evidence().nameHits().stream()
                        .map(h -> new ReplayReport.Evidence(
                                h.party().name(),
                                h.hit().listVersion().toString(),
                                h.hit().entryRef(),
                                h.hit().matchedName(),
                                h.hit().finalScore(),
                                h.hit().hit()))
                        .toList());
        List<String> differences = ReplayComparison.differences(original, replayed);
        var status = differences.isEmpty() ? ReplayReport.Status.IDENTICAL : ReplayReport.Status.DIFFERENT;
        meters.counter("rased.replay", "status", status.name()).increment();
        if (!differences.isEmpty()) {
            LOG.warn("replay.different decision={} differences={}", decisionId, differences.size());
        }
        return report(
                status,
                stored,
                original,
                Optional.of(replayed),
                ruleHits,
                differences,
                "Names screened again against the recorded list versions and scoring rules; behaviour rule and"
                        + " anomaly hits taken from the stored decision.");
    }

    private static ReplayReport report(
            ReplayReport.Status status,
            ScreeningResult stored,
            ReplayReport.Outcome original,
            Optional<ReplayReport.Outcome> replayed,
            List<RuleHitDetails> ruleHits,
            List<String> differences,
            String note) {
        return new ReplayReport(
                status,
                stored.decisionId(),
                stored.paymentId(),
                original,
                replayed,
                stored.listVersions(),
                stored.ruleVersion(),
                stored.modelVersion(),
                stored.monitoringVersion(),
                ruleHits,
                differences,
                note);
    }

    @Override
    public Optional<ScreeningResult> decisionFor(UUID paymentId) {
        return store.findByPayment(paymentId);
    }

    @Override
    public DecisionQuery.Page decisions(DecisionQuery query) {
        return store.find(query);
    }

    @Override
    public DecisionStats stats(Instant from, Instant to) {
        if (!from.isBefore(to)) {
            throw new IllegalArgumentException("from must be before to");
        }
        return store.stats(from, to);
    }

    @Override
    public List<EvidenceDetails> evidenceFor(UUID paymentId) {
        return store.evidenceForPayment(paymentId);
    }

    @Override
    public List<RuleHitDetails> ruleHitsFor(UUID paymentId) {
        return store.ruleHitsForPayment(paymentId);
    }

    @Override
    public List<ListUpdateHit> matchNewNames(PartyToScreen given, ListVersionPublished published) {
        NormalizedName name = normalizer.normalize(given.name());
        if (name.nameTokens().isEmpty() || published.added().isEmpty()) {
            return List.of();
        }
        var party = new Party(name, given.birthYear(), given.nationality());
        var hits = new ArrayList<NameHit>();
        for (AddedEntry entry : published.added()) {
            List<NormalizedName> names = entry.names().stream()
                    .map(normalizer::normalize)
                    .filter(n -> !n.nameTokens().isEmpty())
                    .toList();
            if (names.isEmpty()) {
                continue;
            }
            var candidate = new Candidate(
                    published.versionId(),
                    entry.entryRef(),
                    names,
                    entry.birthYear(),
                    new HashSet<>(entry.nationalities()));
            NameHit hit = scorer.score(party, candidate);
            if (hit.hit()) {
                hits.add(hit);
            }
        }
        return hits.stream()
                .sorted(Comparator.comparing(NameHit::finalScore).reversed())
                .map(h -> new ListUpdateHit(h.listVersion().toString(), h.entryRef(), h.matchedName(), h.finalScore()))
                .toList();
    }

    private Decision decide(ScreeningRequest request) {
        List<PublishedListVersion> versionsUsed = List.of();
        String monitoringVersion = Versions.NO_MONITORING;
        String modelVersion = Versions.NO_MODEL;
        try {
            // First, so the payment is counted even when the name check can't run.
            MonitoringResult behaviour = monitoring.evaluate(activity(request));
            monitoringVersion = behaviour.rulesVersion();
            modelVersion = behaviour.modelVersion();
            versionsUsed = lists.currentVersions();
            Versions versions = versions(versionsUsed, modelVersion, monitoringVersion);
            if (versionsUsed.isEmpty()) {
                LOG.warn("screening.unavailable payment={} reason=no list version published", request.paymentId());
                return DecisionEngine.unavailable(versions);
            }
            var scored = new EnumMap<PartyRole, List<NameHit>>(PartyRole.class);
            scored.put(PartyRole.DEBTOR, score(request.debtor(), versionsUsed));
            scored.put(PartyRole.CREDITOR, score(request.creditor(), versionsUsed));
            return engine.decide(scored, ruleHits(behaviour), versions);
        } catch (RuntimeException e) {
            // The cause's type tells a timeout from an open circuit or a refused connection; its
            // message is left out because it could carry a name.
            LOG.error(
                    "screening.unavailable payment={} reason={} cause={}",
                    request.paymentId(),
                    e.getClass().getName(),
                    e.getCause() == null ? "-" : e.getCause().getClass().getSimpleName());
            return DecisionEngine.unavailable(versions(versionsUsed, modelVersion, monitoringVersion));
        }
    }

    private static PaymentActivity activity(ScreeningRequest request) {
        ScreeningRequest.Activity a = request.activity();
        return new PaymentActivity(
                request.paymentId(), a.customer(), a.amount(), a.currency(), a.creditorCountry(), a.receivedAt());
    }

    private static List<Evidence.RuleHit> ruleHits(MonitoringResult result) {
        return result.hits().stream()
                .map(h -> new Evidence.RuleHit(HoldReason.valueOf(h.rule()), h.detail()))
                .toList();
    }

    private List<NameHit> score(PartyToScreen given, List<PublishedListVersion> versions) {
        NormalizedName name = normalizer.normalize(given.name());
        if (name.nameTokens().isEmpty()) {
            return List.of();
        }
        var party = new Party(name, given.birthYear(), given.nationality());
        var hits = new ArrayList<NameHit>();
        for (Candidate candidate : search.search(name, versions, CANDIDATE_LIMIT)) {
            hits.add(scorer.score(party, candidate));
        }
        return hits;
    }

    private Versions versions(List<PublishedListVersion> used, String modelVersion, String monitoringVersion) {
        return new Versions(
                used.stream().map(PublishedListVersion::id).toList(),
                scorer.rules().version(),
                modelVersion,
                monitoringVersion);
    }

    static DecisionMade event(UUID decisionId, UUID paymentId, Decision decision, Instant decidedAt) {
        List<String> reasons = switch (decision) {
            case Decision.Pass p -> List.of();
            case Decision.Hold h -> h.reasons().stream().map(Enum::name).toList();
        };
        return new DecisionMade(
                decisionId,
                paymentId,
                outcome(decision).name(),
                reasons,
                decision.riskScore().setScale(4, RoundingMode.HALF_UP).toPlainString(),
                decision.versions().lists().stream().map(Object::toString).toList(),
                decision.versions().rules(),
                decision.versions().model(),
                decision.versions().monitoring(),
                decidedAt,
                decision.evidence().nameHits().stream()
                        .map(h -> new DecisionMade.EvidenceItem(
                                h.party().name(),
                                h.hit().listVersion().toString(),
                                h.hit().entryRef(),
                                h.hit().finalScore().toPlainString(),
                                h.hit().hit()))
                        .toList(),
                decision.evidence().ruleHits().stream()
                        .map(r -> new RuleHitDetails(r.reason().name(), r.detail()))
                        .toList());
    }

    private static ScreeningResult.Outcome outcome(Decision decision) {
        return switch (decision) {
            case Decision.Pass p -> ScreeningResult.Outcome.PASS;
            case Decision.Hold h -> ScreeningResult.Outcome.HOLD;
        };
    }
}
