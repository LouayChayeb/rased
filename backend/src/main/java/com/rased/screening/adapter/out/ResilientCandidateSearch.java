package com.rased.screening.adapter.out;

import com.rased.lists.api.PublishedListVersion;
import com.rased.screening.domain.Candidate;
import com.rased.screening.port.CandidateSearch;
import com.rased.shared.name.NormalizedName;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Wraps the real candidate search with a timeout and a circuit breaker (US-11, ADR-0003).
 *
 * <ul>
 *   <li><b>Timeout:</b> a search that takes longer than the limit is abandoned and counts as a
 *       failure, so a slow Elasticsearch can't make payments wait.
 *   <li><b>Circuit breaker:</b> when too many recent searches failed, the circuit "opens" and
 *       later searches fail at once, without even trying, until a waiting time has passed. Then a
 *       few trial searches are let through; if they work, the circuit closes again. This protects
 *       a struggling Elasticsearch and answers fast while it is down (AC-US-11.3).
 * </ul>
 *
 * <p>Every failure here is thrown as {@link SearchUnavailableException}; {@code ScreeningService}
 * turns it into {@code Hold(SCREENING_UNAVAILABLE)}. There is no retry: in the payment path a
 * retry costs time, and the fallback (hold) is already safe.
 */
public final class ResilientCandidateSearch implements CandidateSearch {

    private static final int WARM_UP_SEARCHES = 5;

    private final CandidateSearch delegate;
    private final CircuitBreaker breaker;
    private final long timeoutMillis;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public ResilientCandidateSearch(CandidateSearch delegate, CircuitBreaker breaker, ScreeningProperties properties) {
        this.delegate = delegate;
        this.breaker = breaker;
        this.timeoutMillis = properties.searchTimeout().toMillis();
    }

    @Override
    public List<Candidate> search(NormalizedName name, List<PublishedListVersion> versions, int limit) {
        try {
            return breaker.executeCallable(() -> withTimeout(name, versions, limit));
        } catch (SearchUnavailableException e) {
            throw e;
        } catch (Exception e) {
            // CallNotPermittedException (circuit open) and anything else the delegate threw.
            throw new SearchUnavailableException(e.getClass().getSimpleName(), e);
        }
    }

    /**
     * Straight to Elasticsearch, without the timeout and outside the circuit breaker: on a cold
     * start the first searches can take longer than the limit, and counted as failures they would
     * open the circuit and hold the first payments as SCREENING_UNAVAILABLE.
     */
    @Override
    public void warmUp(List<PublishedListVersion> versions) {
        if (versions.isEmpty()) {
            return;
        }
        var probe = new NormalizedName(new TreeSet<>(List.of("WARMUP", "PROBE", "NAME")));
        for (int i = 0; i < WARM_UP_SEARCHES; i++) {
            try {
                delegate.search(probe, versions, 5);
            } catch (RuntimeException e) {
                return; // Elasticsearch is down: the real searches will say so, fail closed
            }
        }
    }

    private List<Candidate> withTimeout(NormalizedName name, List<PublishedListVersion> versions, int limit)
            throws InterruptedException {
        Future<List<Candidate>> future = executor.submit(() -> delegate.search(name, versions, limit));
        try {
            return future.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new SearchUnavailableException("timeout after " + timeoutMillis + " ms", e);
        } catch (ExecutionException e) {
            throw new SearchUnavailableException(e.getCause().getClass().getSimpleName(), e.getCause());
        }
    }

    /** The candidate search could not answer in time, failed, or was skipped because the circuit is open. */
    public static class SearchUnavailableException extends RuntimeException {
        public SearchUnavailableException(String reason, Throwable cause) {
            super("candidate search unavailable: " + reason, cause);
        }
    }
}
