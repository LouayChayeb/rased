package com.rased.cases.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import com.rased.screening.api.DecisionMade;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CaseServiceTest {

    static class FakeStore implements CaseStore {
        final List<ReviewCase> cases = new ArrayList<>();
        Set<CaseStatus> lastStatuses;

        @Override
        public boolean saveIfNew(ReviewCase c) {
            if (cases.stream().anyMatch(x -> x.decisionId().equals(c.decisionId()))) {
                return false;
            }
            return cases.add(c);
        }

        @Override
        public Page queue(Set<CaseStatus> statuses, int page, int size) {
            lastStatuses = statuses;
            var items = cases.stream()
                    .filter(c -> statuses.contains(c.status()))
                    .sorted(Comparator.comparing(ReviewCase::riskScore).reversed())
                    .toList();
            return new Page(items, page, size, items.size());
        }
    }

    private final FakeStore store = new FakeStore();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final CaseService service = new CaseService(store, meters);

    static DecisionMade decision(UUID decisionId, String outcome, String risk) {
        return new DecisionMade(
                decisionId,
                UUID.randomUUID(),
                outcome,
                outcome.equals("HOLD") ? List.of("SANCTIONS_MATCH") : List.of(),
                risk,
                List.of("OFAC_SDN#1"),
                "thresholds-v2",
                "none",
                Instant.parse("2026-12-14T10:00:00Z"),
                List.of());
    }

    @Test
    void hold_opensOneCase_evenWhenTheEventComesTwice() { // AC-US-13.1
        DecisionMade hold = decision(UUID.randomUUID(), "HOLD", "0.9100");

        service.onDecision(hold);
        service.onDecision(hold);

        assertThat(store.cases).singleElement().satisfies(c -> {
            assertThat(c.decisionId()).isEqualTo(hold.decisionId());
            assertThat(c.paymentId()).isEqualTo(hold.paymentId());
            assertThat(c.status()).isEqualTo(CaseStatus.OPEN);
            assertThat(c.riskScore()).isEqualByComparingTo("0.91");
            assertThat(c.holdReasons()).containsExactly("SANCTIONS_MATCH");
        });
        assertThat(meters.counter("rased.cases.opened").count()).isEqualTo(1);
    }

    @Test
    void pass_opensNoCase() {
        service.onDecision(decision(UUID.randomUUID(), "PASS", "0.1000"));

        assertThat(store.cases).isEmpty();
    }

    @Test
    void queueWithoutStatus_showsCasesThatStillNeedWork() {
        service.queue(Set.of(), 0, 50);

        assertThat(store.lastStatuses).containsExactlyInAnyOrder(CaseStatus.OPEN, CaseStatus.IN_REVIEW);
    }

    @Test
    void queue_refusesBadPaging() {
        assertThatThrownBy(() -> service.queue(Set.of(), -1, 50)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.queue(Set.of(), 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.queue(Set.of(), 0, 201)).isInstanceOf(IllegalArgumentException.class);
    }
}
