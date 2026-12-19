package com.rased.screening.adapter.out;

import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Publishes pending outbox rows to Kafka (ADR-0008): every half second it takes up to a batch of
 * unpublished rows, oldest first, sends each and waits for Kafka to confirm, then stamps {@code
 * published_at}. It never deletes rows.
 *
 * <p>Delivery is <b>at least once</b>: if the app stops after Kafka confirmed but before the stamp
 * is committed, the row is sent again on restart. Consumers drop duplicates by {@code eventId}.
 * {@code for update skip locked} lets several app instances run the relay without sending the
 * same row twice at the same time.
 *
 * <p>Metrics {@code rased.outbox.pending} (rows waiting to be published) and {@code
 * rased.outbox.oldest.age.seconds} (how long the oldest one has waited): the queue lag.
 */
@Component
@ConditionalOnProperty(name = "rased.outbox.relay-enabled", havingValue = "true", matchIfMissing = true)
class OutboxRelay {

    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelay.class);
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(10);
    private static final int MAX_ROUNDS = 20;

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int batchSize;
    private final AtomicLong pending = new AtomicLong();
    private final AtomicLong oldestAgeSeconds = new AtomicLong();

    OutboxRelay(
            JdbcClient jdbc,
            KafkaTemplate<String, String> kafka,
            TransactionTemplate tx,
            Clock clock,
            MeterRegistry meters,
            @Value("${rased.outbox.batch-size:100}") int batchSize) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.tx = tx;
        this.clock = clock;
        this.batchSize = batchSize;
        meters.gauge("rased.outbox.pending", pending);
        meters.gauge("rased.outbox.oldest.age.seconds", oldestAgeSeconds);
    }

    record Row(UUID id, String topic, String eventKey, String payload) {}

    @Scheduled(fixedDelayString = "${rased.outbox.poll-interval:500ms}")
    void publishPending() {
        try {
            // A full batch means more are waiting: keep going (up to 20 batches) instead of
            // sleeping until the next round.
            for (int round = 0; round < MAX_ROUNDS; round++) {
                Integer sent = tx.execute(status -> publishBatch());
                if (sent == null || sent < batchSize) {
                    break;
                }
            }
        } catch (RuntimeException e) {
            // Kafka or the database is down: the rows stay pending and are retried next round.
            LOG.warn("outbox.publish.failed reason={}", e.getClass().getName());
        } finally {
            measureLag();
        }
    }

    /** Updated after every round, also a failed one: a stopped Kafka must show as a growing lag. */
    private void measureLag() {
        try {
            var lag = jdbc.sql("select count(*) as n, min(created_at) as oldest from outbox_event"
                            + " where published_at is null")
                    .query((rs, i) -> new long[] {
                        rs.getLong("n"),
                        rs.getTimestamp("oldest") == null
                                ? 0
                                : Math.max(
                                        0,
                                        Duration.between(
                                                        rs.getTimestamp("oldest")
                                                                .toInstant(),
                                                        clock.instant())
                                                .toSeconds())
                    })
                    .single();
            pending.set(lag[0]);
            oldestAgeSeconds.set(lag[1]);
        } catch (RuntimeException e) {
            LOG.warn("outbox.lag.unknown reason={}", e.getClass().getName());
        }
    }

    /**
     * Sends the whole batch at once and waits for every acknowledgement, then marks the rows in
     * one statement. It used to wait for each message before sending the next, which capped
     * publishing near 100 a second: after a Kafka outage the backlog took minutes to clear (load
     * test, T-6.1). If any send fails, no row is marked and the whole batch is sent again next
     * round; Kafka may then hold some decisions twice, which consumers ignore (at-least-once).
     */
    private int publishBatch() {
        List<Row> rows = jdbc.sql("select id, topic, event_key, payload::text as payload from outbox_event"
                        + " where published_at is null order by created_at limit ? for update skip locked")
                .param(batchSize)
                .query(Row.class)
                .list();
        if (rows.isEmpty()) {
            return 0;
        }
        var sends = rows.stream()
                .map(row -> kafka.send(row.topic(), row.eventKey(), row.payload()))
                .toList();
        for (int i = 0; i < sends.size(); i++) {
            await(sends.get(i), rows.get(i));
        }
        jdbc.sql("update outbox_event set published_at = ? where id = any(?)")
                .params(
                        Timestamp.from(clock.instant()),
                        rows.stream().map(Row::id).toArray(UUID[]::new))
                .update();
        return rows.size();
    }

    private static void await(CompletableFuture<?> send, Row row) {
        try {
            send.get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while publishing outbox row " + row.id(), e);
        } catch (Exception e) {
            throw new IllegalStateException("publishing outbox row " + row.id() + " failed", e);
        }
    }
}
