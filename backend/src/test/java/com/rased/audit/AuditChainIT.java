package com.rased.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.rased.PostgresTestcontainer;
import com.rased.TestJwts;
import com.rased.screening.api.DecisionMade;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * TC-26 and TC-32 (AC-US-24.1 to AC-US-24.3) against real PostgreSQL: decisions land in the hash chain, the
 * app's database role can't change or delete entries, and an entry edited behind the app's back
 * is named by the verifier.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class AuditChainIT {

    @LocalServerPort
    int port;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void everyDecision_isChained_andTheChainVerifies() throws Exception {
        long before = count();
        List<UUID> payments = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        payments.forEach(this::decide);

        await().atMost(Duration.ofSeconds(10)).until(() -> count() == before + payments.size());
        String payload = jdbc.sql("select payload::text from audit_entry where payload->>'paymentId' = ?")
                .param(payments.get(1).toString())
                .query(String.class)
                .single();
        assertThat(payload).contains("\"outcome\":\"HOLD\"", "\"entryRef\":\"900001\"");
        assertThat(jdbc.sql("select count(*) from event_publication where completion_date is null")
                        .query(Long.class)
                        .single())
                .as("every published decision was handled by the audit listener")
                .isZero();

        JsonNode verify = verify();
        assertThat(verify.get("valid").asBoolean()).isTrue();
        assertThat(verify.get("checked").asLong()).isGreaterThanOrEqualTo(before + payments.size());
        assertThat(verify.get("lastHash").asString()).hasSize(64);
    }

    @Test
    void entriesCannotBeChangedOrDeleted() {
        decide(UUID.randomUUID());
        await().atMost(Duration.ofSeconds(10)).until(() -> count() > 0);

        // The app's role only has select and insert (AC-US-24.2).
        assertThatThrownBy(() -> asAppRole("update audit_entry set actor = 'x'"))
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("permission denied for table audit_entry");
        assertThatThrownBy(() -> asAppRole("delete from audit_entry"))
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("permission denied for table audit_entry");
        Long visible = tx.execute(s -> {
            jdbc.sql("set local role rased_app").update();
            return jdbc.sql("select count(*) from audit_entry")
                    .query(Long.class)
                    .single();
        });
        assertThat(visible).isPositive();

        // Even the table owner is stopped by the trigger.
        assertThatThrownBy(() -> jdbc.sql("update audit_entry set actor = 'x'").update())
                .rootCause()
                .hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.sql("delete from audit_entry").update()).hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.sql("truncate audit_entry").update()).hasMessageContaining("immutable");
    }

    @Test
    void entryEditedBehindTheAppsBack_isNamedByTheVerifier() throws Exception {
        decide(UUID.randomUUID());
        decide(UUID.randomUUID());
        await().atMost(Duration.ofSeconds(10)).until(() -> count() >= 2);
        long seq = jdbc.sql("select max(seq) - 1 from audit_entry")
                .query(Long.class)
                .single();
        String original = jdbc.sql("select payload::text from audit_entry where seq = ?")
                .param(seq)
                .query(String.class)
                .single();

        // Someone with superuser rights switches the trigger off and edits an entry (AC-US-24.3).
        superuserEdit(seq, original.replace("HOLD", "PASS"));
        try {
            JsonNode verify = verify();

            assertThat(verify.get("valid").asBoolean()).isFalse();
            assertThat(verify.get("firstBrokenSeq").asLong()).isEqualTo(seq);
            assertThat(verify.get("problem").asString()).isEqualTo("CONTENT_CHANGED");
            assertThat(verify.get("checked").asLong()).isEqualTo(seq - 1);
        } finally {
            superuserEdit(seq, original);
        }
        assertThat(verify().get("valid").asBoolean()).isTrue();
    }

    private void decide(UUID paymentId) {
        var event = new DecisionMade(
                UUID.randomUUID(),
                paymentId,
                "HOLD",
                List.of("SANCTIONS_MATCH"),
                "0.9100",
                List.of("OFAC_SDN#1", "UN_CONSOLIDATED#1"),
                "thresholds-v2",
                "none",
                "rules-v1",
                Instant.now(),
                List.of(new DecisionMade.EvidenceItem("CREDITOR", "OFAC_SDN#1", "900001", "0.9100", true)),
                List.of());
        tx.executeWithoutResult(s -> events.publishEvent(event));
    }

    private long count() {
        return jdbc.sql("select count(*) from audit_entry").query(Long.class).single();
    }

    private void asAppRole(String sql) {
        tx.executeWithoutResult(s -> {
            jdbc.sql("set local role rased_app").update();
            jdbc.sql(sql).update();
        });
    }

    private void superuserEdit(long seq, String payload) {
        tx.executeWithoutResult(s -> {
            jdbc.sql("alter table audit_entry disable trigger audit_entry_immutable")
                    .update();
            jdbc.sql("update audit_entry set payload = ?::json where seq = ?")
                    .params(payload, seq)
                    .update();
            jdbc.sql("alter table audit_entry enable trigger audit_entry_immutable")
                    .update();
        });
    }

    private JsonNode verify() throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/audit/verify"))
                        .header("Authorization", "Bearer " + TestJwts.user("admin1", "admin"))
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }
}
