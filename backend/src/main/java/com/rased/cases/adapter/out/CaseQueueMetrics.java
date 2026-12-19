package com.rased.cases.adapter.out;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The analysts' queue as metrics (NFR-OBS-01, dashboard "Compliance operations"):
 * {@code rased.cases.open} (cases nobody has decided yet) and {@code
 * rased.cases.open.oldest.age.seconds} (how long the oldest of them has waited). Read from the
 * database each time metrics are exported, about once a minute.
 */
@Component
class CaseQueueMetrics implements MeterBinder {

    private static final String OPEN = "status in ('OPEN', 'IN_REVIEW')";

    private final JdbcClient jdbc;
    private final Clock clock;

    CaseQueueMetrics(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("rased.cases.open", this, CaseQueueMetrics::openCases)
                .description("Cases waiting for an analyst")
                .register(registry);
        Gauge.builder("rased.cases.open.oldest.age.seconds", this, CaseQueueMetrics::oldestAgeSeconds)
                .description("How long the oldest undecided case has waited")
                .register(registry);
    }

    double openCases() {
        return jdbc.sql("select count(*) from review_case where " + OPEN)
                .query(Long.class)
                .single();
    }

    double oldestAgeSeconds() {
        Timestamp oldest = jdbc.sql("select min(opened_at) from review_case where " + OPEN)
                .query(Timestamp.class)
                .list()
                .getFirst();
        return oldest == null
                ? 0
                : Math.max(
                        0, Duration.between(oldest.toInstant(), clock.instant()).toSeconds());
    }
}
