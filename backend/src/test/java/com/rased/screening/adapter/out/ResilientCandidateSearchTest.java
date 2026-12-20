package com.rased.screening.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.lists.api.PublishedListVersion;
import com.rased.screening.domain.Candidate;
import com.rased.screening.port.CandidateSearch;
import com.rased.shared.ListVersionId;
import com.rased.shared.name.NameNormalizer;
import com.rased.shared.name.NormalizedName;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** TC-13 at unit level (AC-US-11.1, AC-US-11.3): timeouts and the circuit breaker. */
class ResilientCandidateSearchTest {

    private static final NormalizedName NAME = new NameNormalizer().normalize("Mohamed Ben Ali");
    private static final List<PublishedListVersion> VERSIONS =
            List.of(new PublishedListVersion(new ListVersionId("OFAC_SDN", 1), "idx"));
    private static final ScreeningProperties PROPS =
            new ScreeningProperties(Duration.ofMillis(50), 4, 50, Duration.ofMinutes(1), 0);

    private final AtomicInteger calls = new AtomicInteger();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    private ResilientCandidateSearch search(CandidateSearch delegate) {
        return new ResilientCandidateSearch(delegate, CandidateSearches.breaker(PROPS, meters), PROPS);
    }

    @Test
    void fastSearch_passesThrough() {
        List<Candidate> none = List.of();
        assertThat(search((n, v, l) -> none).search(NAME, VERSIONS, 20)).isSameAs(none);
    }

    @Test
    void slowSearch_isAbandonedAtTheTimeout() {
        var slow = search((n, v, l) -> {
            calls.incrementAndGet();
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return List.of();
        });

        long start = System.nanoTime();
        assertThatThrownBy(() -> slow.search(NAME, VERSIONS, 20))
                .isInstanceOf(ResilientCandidateSearch.SearchUnavailableException.class)
                .hasMessageContaining("timeout");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(1));
    }

    @Test
    void afterEnoughFailures_theCircuitOpens_andCallsFailWithoutTrying() { // AC-US-11.3
        var failing = search((n, v, l) -> {
            calls.incrementAndGet();
            throw new IllegalStateException("connection refused");
        });
        for (int i = 0; i < PROPS.breakerWindow(); i++) {
            assertThatThrownBy(() -> failing.search(NAME, VERSIONS, 20))
                    .isInstanceOf(ResilientCandidateSearch.SearchUnavailableException.class);
        }
        int triedBeforeOpen = calls.get();

        assertThatThrownBy(() -> failing.search(NAME, VERSIONS, 20))
                .isInstanceOf(ResilientCandidateSearch.SearchUnavailableException.class)
                .hasMessageContaining("CallNotPermittedException");
        assertThat(calls.get())
                .as("the open circuit does not call Elasticsearch")
                .isEqualTo(triedBeforeOpen);
        assertThat(meters.get("resilience4j.circuitbreaker.state")
                        .tag("name", CandidateSearches.BREAKER)
                        .tag("state", CircuitBreaker.State.OPEN.name().toLowerCase(java.util.Locale.ROOT))
                        .gauge()
                        .value())
                .isEqualTo(1.0);
    }

    @Test
    void warmUp_waitsForSlowColdSearches_withoutOpeningTheCircuit() {
        var cold = search((n, v, l) -> {
            calls.incrementAndGet();
            try {
                Thread.sleep(80); // slower than the 50 ms limit, like a cold index
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return List.of();
        });

        cold.warmUp(VERSIONS);

        assertThat(calls.get()).isGreaterThanOrEqualTo(PROPS.breakerWindow());
        assertThat(meters.get("resilience4j.circuitbreaker.state")
                        .tag("name", CandidateSearches.BREAKER)
                        .tag("state", CircuitBreaker.State.CLOSED.name().toLowerCase(java.util.Locale.ROOT))
                        .gauge()
                        .value())
                .as("warm-up searches are not counted by the circuit breaker")
                .isEqualTo(1.0);
    }

    @Test
    void warmUp_stopsQuietly_whenElasticsearchIsDown_orThereIsNoListYet() {
        var failing = search((n, v, l) -> {
            calls.incrementAndGet();
            throw new IllegalStateException("connection refused");
        });

        failing.warmUp(List.of());
        assertThat(calls.get()).isZero();

        failing.warmUp(VERSIONS);
        assertThat(calls.get()).isEqualTo(1);
    }
}
