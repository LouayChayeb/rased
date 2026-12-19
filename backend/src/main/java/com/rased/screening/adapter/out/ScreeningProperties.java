package com.rased.screening.adapter.out;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limits on calls in the payment path (ERROR_HANDLING, US-11). Defaults follow the table there:
 * Elasticsearch gets 100 ms, and the circuit opens when half of the last 100 calls failed, then
 * waits 2 s before letting a few trial calls through (application.yml).
 *
 * @param searchTimeout longest wait for one candidate search
 * @param breakerWindow number of recent calls the failure rate is computed over
 * @param breakerFailureRate percentage of failed calls that opens the circuit
 * @param breakerOpenFor how long the circuit stays open before trial calls
 * @param cachedNames most names whose candidates are kept in memory (CachingCandidateSearch); 0
 *     means the default
 */
@ConfigurationProperties("rased.screening")
public record ScreeningProperties(
        Duration searchTimeout,
        int breakerWindow,
        float breakerFailureRate,
        Duration breakerOpenFor,
        long cachedNames) {

    public ScreeningProperties {
        if (searchTimeout == null) {
            searchTimeout = Duration.ofMillis(100);
        }
        if (breakerWindow <= 0) {
            breakerWindow = 100;
        }
        if (breakerFailureRate <= 0) {
            breakerFailureRate = 50;
        }
        if (breakerOpenFor == null) {
            breakerOpenFor = Duration.ofSeconds(2);
        }
        if (cachedNames <= 0) {
            cachedNames = 200_000;
        }
    }
}
