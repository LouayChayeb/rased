package com.rased.screening.port;

import com.rased.screening.api.ScreeningResult;
import com.rased.screening.domain.Decision;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Persistence of decisions and their evidence. Stored decisions are never changed. */
public interface DecisionStore {

    /** Stores the decision and all its evidence in one transaction. */
    void save(UUID decisionId, UUID paymentId, Decision decision, Instant decidedAt);

    Optional<ScreeningResult> findByPayment(UUID paymentId);
}
