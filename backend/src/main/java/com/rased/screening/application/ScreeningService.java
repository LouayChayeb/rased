package com.rased.screening.application;

import com.rased.lists.api.ListsApi;
import com.rased.lists.api.PublishedListVersion;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningRequest;
import com.rased.screening.api.ScreeningRequest.PartyToScreen;
import com.rased.screening.api.ScreeningResult;
import com.rased.screening.domain.Candidate;
import com.rased.screening.domain.Decision;
import com.rased.screening.domain.DecisionEngine;
import com.rased.screening.domain.MatchScorer;
import com.rased.screening.domain.NameHit;
import com.rased.screening.domain.Party;
import com.rased.screening.domain.PartyRole;
import com.rased.screening.domain.Versions;
import com.rased.screening.port.CandidateSearch;
import com.rased.screening.port.DecisionStore;
import com.rased.shared.name.NameNormalizer;
import com.rased.shared.name.NormalizedName;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Screens one payment (US-10): current list versions → candidates per party → scores → decision →
 * stored with its evidence and versions.
 *
 * <p>If anything before the decision fails (lists unreadable, Elasticsearch down), the payment is
 * held with {@code SCREENING_UNAVAILABLE} (fail closed, ADR-0003). Timeouts and circuit breakers
 * around the calls come with US-11. Logs never contain names (NFR-SEC).
 */
@Service
public class ScreeningService implements ScreeningApi {

    /** Candidates fetched per party; the scorer decides which of them are hits. */
    static final int CANDIDATE_LIMIT = 20;

    private static final Logger LOG = LoggerFactory.getLogger(ScreeningService.class);

    private final ListsApi lists;
    private final CandidateSearch search;
    private final MatchScorer scorer;
    private final DecisionEngine engine = new DecisionEngine();
    private final DecisionStore store;
    private final Clock clock;
    private final MeterRegistry meters;
    private final NameNormalizer normalizer = new NameNormalizer();

    public ScreeningService(
            ListsApi lists,
            CandidateSearch search,
            MatchScorer scorer,
            DecisionStore store,
            Clock clock,
            MeterRegistry meters) {
        this.lists = lists;
        this.search = search;
        this.scorer = scorer;
        this.store = store;
        this.clock = clock;
        this.meters = meters;
    }

    @Override
    public ScreeningResult screen(ScreeningRequest request) {
        Decision decision = decide(request);
        UUID decisionId = UUID.randomUUID();
        // PostgreSQL keeps microseconds; truncating here keeps the stored and returned time equal.
        Instant decidedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        store.save(decisionId, request.paymentId(), decision, decidedAt);
        meters.counter("rased.screening.decisions", "outcome", outcome(decision).name())
                .increment();
        return toResult(decisionId, request.paymentId(), decision, decidedAt);
    }

    @Override
    public Optional<ScreeningResult> decisionFor(UUID paymentId) {
        return store.findByPayment(paymentId);
    }

    private Decision decide(ScreeningRequest request) {
        List<PublishedListVersion> versionsUsed = List.of();
        try {
            versionsUsed = lists.currentVersions();
            Versions versions = versions(versionsUsed);
            if (versionsUsed.isEmpty()) {
                LOG.warn("screening.unavailable payment={} reason=no list version published", request.paymentId());
                return DecisionEngine.unavailable(versions);
            }
            var scored = new EnumMap<PartyRole, List<NameHit>>(PartyRole.class);
            scored.put(PartyRole.DEBTOR, score(request.debtor(), versionsUsed));
            scored.put(PartyRole.CREDITOR, score(request.creditor(), versionsUsed));
            return engine.decide(scored, versions);
        } catch (RuntimeException e) {
            LOG.error(
                    "screening.unavailable payment={} reason={}",
                    request.paymentId(),
                    e.getClass().getName());
            return DecisionEngine.unavailable(versions(versionsUsed));
        }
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

    private Versions versions(List<PublishedListVersion> used) {
        return new Versions(
                used.stream().map(PublishedListVersion::id).toList(),
                scorer.rules().version(),
                Versions.NO_MODEL);
    }

    static ScreeningResult toResult(UUID decisionId, UUID paymentId, Decision decision, Instant decidedAt) {
        List<String> reasons = switch (decision) {
            case Decision.Pass p -> List.of();
            case Decision.Hold h -> h.reasons().stream().map(Enum::name).toList();
        };
        return new ScreeningResult(
                decisionId,
                paymentId,
                outcome(decision),
                reasons,
                decision.riskScore(),
                decision.versions().lists().stream().map(Object::toString).toList(),
                decision.versions().rules(),
                decision.versions().model(),
                decidedAt);
    }

    private static ScreeningResult.Outcome outcome(Decision decision) {
        return switch (decision) {
            case Decision.Pass p -> ScreeningResult.Outcome.PASS;
            case Decision.Hold h -> ScreeningResult.Outcome.HOLD;
        };
    }
}
