package com.rased.cases.application;

import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import com.rased.screening.api.DecisionMade;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Opens a case for every held payment and serves the alert queue (US-13). */
@Service
public class CaseService {

    private static final Logger LOG = LoggerFactory.getLogger(CaseService.class);
    public static final int MAX_PAGE_SIZE = 200;

    private final CaseStore store;
    private final MeterRegistry meters;

    public CaseService(CaseStore store, MeterRegistry meters) {
        this.store = store;
        this.meters = meters;
    }

    /** Opens a case when the decision is a Hold (FR-CAS-01); a Pass needs none. */
    public void onDecision(DecisionMade decision) {
        if (!"HOLD".equals(decision.outcome())) {
            return;
        }
        var c = ReviewCase.open(
                UUID.randomUUID(),
                decision.decisionId(),
                decision.paymentId(),
                new BigDecimal(decision.riskScore()),
                decision.holdReasons(),
                decision.decidedAt());
        if (store.saveIfNew(c)) {
            meters.counter("rased.cases.opened").increment();
            LOG.info("case.opened case={} decision={} reasons={}", c.id(), c.decisionId(), c.holdReasons());
        }
    }

    /**
     * The alert queue. Without statuses: the cases that still need work ({@link
     * CaseStatus#isOpen()}).
     */
    public CaseStore.Page queue(Set<CaseStatus> statuses, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("page must be >= 0 and size between 1 and " + MAX_PAGE_SIZE);
        }
        Set<CaseStatus> wanted =
                statuses == null || statuses.isEmpty() ? EnumSet.of(CaseStatus.OPEN, CaseStatus.IN_REVIEW) : statuses;
        return store.queue(wanted, page, size);
    }
}
