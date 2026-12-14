package com.rased.cases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.rased.PostgresTestcontainer;
import com.rased.lists.api.ListVersionPublished;
import com.rased.lists.api.ListVersionPublished.AddedEntry;
import com.rased.shared.ListVersionId;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * TC-03 (AC-US-03.1, AC-US-03.2) against real PostgreSQL, with the real normaliser, matchers and
 * thresholds: a counterparty paid last week is caught when a new UN version adds its name, and a
 * version without new names opens nothing.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class RescreenIT {

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    JdbcClient jdbc;

    @Test
    void customerSeenLastWeek_isCaught_whenANewVersionAddsItsName() { // AC-US-03.1
        String unique = "Zephyrine " + Long.toString(System.nanoTime(), 36).replaceAll("\\d", "");
        UUID payment = storePayment(unique + " Trading SARL", Instant.now().minus(7, ChronoUnit.DAYS));
        var version = new ListVersionId("UN_CONSOLIDATED", 1000 + (System.nanoTime() % 100000));

        publish(new ListVersionPublished(
                version,
                Optional.of(new ListVersionId("UN_CONSOLIDATED", 999)),
                List.of(new AddedEntry(
                        "QDe.TC03", List.of(unique.toUpperCase() + " TRADING"), Optional.empty(), List.of()))));

        await().atMost(Duration.ofSeconds(10)).until(() -> listCases(payment) == 1);
        var row = jdbc.sql("select hold_reasons[1] as reason, list_version, list_entry_ref, list_party, decision_id,"
                        + " status from review_case where payment_id = ?")
                .param(payment)
                .query()
                .singleRow();
        assertThat(row)
                .containsEntry("reason", "LIST_UPDATE_MATCH")
                .containsEntry("list_version", version.toString())
                .containsEntry("list_entry_ref", "QDe.TC03")
                .containsEntry("list_party", "CREDITOR")
                .containsEntry("status", "OPEN");
        assertThat(row.get("decision_id")).isNull();

        // The same event again (a re-delivery) opens nothing new.
        publish(new ListVersionPublished(
                version,
                Optional.empty(),
                List.of(new AddedEntry(
                        "QDe.TC03", List.of(unique.toUpperCase() + " TRADING"), Optional.empty(), List.of()))));
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).until(() -> true);
        assertThat(listCases(payment)).isEqualTo(1);
    }

    @Test
    void versionWithoutNewNames_opensNoCase() { // AC-US-03.2
        UUID payment = storePayment("Acme Trading SARL", Instant.now().minus(7, ChronoUnit.DAYS));

        publish(new ListVersionPublished(
                new ListVersionId("UN_CONSOLIDATED", 2000 + (System.nanoTime() % 100000)),
                Optional.of(new ListVersionId("UN_CONSOLIDATED", 1999)),
                List.of()));

        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).until(() -> true);
        assertThat(listCases(payment)).isZero();
    }

    @Test
    void customerSeenOutsideTheWindow_isNotRescreened() {
        UUID old = storePayment("Quillon Ventures Ltd", Instant.now().minus(400, ChronoUnit.DAYS));

        publish(new ListVersionPublished(
                new ListVersionId("UN_CONSOLIDATED", 3000 + (System.nanoTime() % 100000)),
                Optional.empty(),
                List.of(new AddedEntry("QDe.OLD", List.of("QUILLON VENTURES"), Optional.empty(), List.of()))));

        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).until(() -> true);
        assertThat(listCases(old)).isZero();
    }

    private void publish(ListVersionPublished event) {
        tx.executeWithoutResult(s -> events.publishEvent(event));
    }

    private UUID storePayment(String creditor, Instant at) {
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into payment (id, idempotency_key, body_hash, end_to_end_id, debtor_name,"
                        + " debtor_account_masked, debtor_country, creditor_name, creditor_account_masked,"
                        + " creditor_country, amount, currency, channel, received_at)"
                        + " values (?, ?, ?, 'E2E-TC03', 'Karim Mansour', 'TN59 •••• 1234', 'TN', ?,"
                        + " 'FR76 •••• 5678', 'FR', 100, 'TND', 'TRANSFER', ?)")
                .params(id, "tc03-" + id, "0".repeat(64), creditor, Timestamp.from(at))
                .update();
        return id;
    }

    private long listCases(UUID payment) {
        return jdbc.sql("select count(*) from review_case where payment_id = ? and list_version is not null")
                .param(payment)
                .query(Long.class)
                .single();
    }
}
