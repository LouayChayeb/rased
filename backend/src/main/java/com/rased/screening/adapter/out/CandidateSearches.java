package com.rased.screening.adapter.out;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.rased.screening.port.CandidateSearch;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.micrometer.core.instrument.MeterRegistry;

/** Builds the candidate search used in the payment path. */
public final class CandidateSearches {

    /** Name of the circuit breaker, also its tag in the {@code resilience4j_circuitbreaker_*} metrics. */
    public static final String BREAKER = "elasticsearch-candidates";

    private CandidateSearches() {}

    public static CandidateSearch resilientElasticsearch(
            ElasticsearchClient client, ScreeningProperties properties, MeterRegistry meters) {
        return new CachingCandidateSearch(
                new ResilientCandidateSearch(
                        new ElasticsearchCandidateSearch(client), breaker(properties, meters), properties),
                properties.cachedNames(),
                meters);
    }

    static CircuitBreaker breaker(ScreeningProperties p, MeterRegistry meters) {
        var config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(p.breakerWindow())
                .minimumNumberOfCalls(p.breakerWindow())
                .failureRateThreshold(p.breakerFailureRate())
                .waitDurationInOpenState(p.breakerOpenFor())
                .permittedNumberOfCallsInHalfOpenState(10)
                .automaticTransitionFromOpenToHalfOpenEnabled(false)
                .build();
        var registry = CircuitBreakerRegistry.of(config);
        TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(registry).bindTo(meters);
        return registry.circuitBreaker(BREAKER);
    }
}
