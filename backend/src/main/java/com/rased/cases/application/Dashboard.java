package com.rased.cases.application;

import com.rased.cases.domain.CaseStatus;
import com.rased.cases.port.CaseStore;
import com.rased.lists.api.ListsApi;
import com.rased.screening.api.DecisionStats;
import com.rased.screening.api.ScreeningApi;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * The console's first screen: what was screened in the last hours, why payments were held, how
 * many cases wait, and which list versions screen payments now. Everything is counted from stored
 * data; nothing is estimated or invented.
 */
@Service
public class Dashboard {

    public static final int MAX_HOURS = 24 * 30;

    private final ScreeningApi screening;
    private final CaseStore cases;
    private final ListsApi lists;
    private final Clock clock;

    public Dashboard(ScreeningApi screening, CaseStore cases, ListsApi lists, Clock clock) {
        this.screening = screening;
        this.cases = cases;
        this.lists = lists;
        this.clock = clock;
    }

    public record View(
            Instant from,
            Instant to,
            DecisionStats decisions,
            Map<CaseStatus, Long> casesByStatus,
            long approvalsWaiting,
            List<String> listVersions) {}

    /** The last {@code hours} hours, up to now. */
    public View lastHours(int hours) {
        if (hours < 1 || hours > MAX_HOURS) {
            throw new IllegalArgumentException("hours must be between 1 and " + MAX_HOURS);
        }
        Instant to = clock.instant();
        Instant from = to.minus(Duration.ofHours(hours));
        return new View(
                from,
                to,
                screening.stats(from, to),
                cases.countByStatus(),
                cases.pendingApprovals().size(),
                lists.currentVersions().stream().map(v -> v.id().toString()).toList());
    }
}
