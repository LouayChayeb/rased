package com.rased.cases;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.PostgresTestcontainer;
import com.rased.TestJwts;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code GET /api/v1/dashboard} against real PostgreSQL. Other tests share the database, so the
 * checks compare counts before and after this test's own decisions.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class DashboardIT {

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void countsTheDecisionsOfTheWindow() throws Exception {
        JsonNode before = get("/api/v1/dashboard?hours=2");

        decision("PASS", "{}", "0.0500", Instant.now().minusSeconds(30));
        decision("HOLD", "{SANCTIONS_MATCH,ANOMALY}", "0.9300", Instant.now().minusSeconds(20));
        decision("HOLD", "{STRUCTURING}", "0.8100", Instant.now().minusSeconds(10));
        decision("HOLD", "{STRUCTURING}", "0.8100", Instant.now().minusSeconds(3 * 3600)); // outside

        JsonNode after = get("/api/v1/dashboard?hours=2");

        assertThat(diff(before, after, "screened", "passed")).isEqualTo(1);
        assertThat(diff(before, after, "screened", "held")).isEqualTo(2);
        assertThat(diff(before, after, "screened", "total")).isEqualTo(3);
        assertThat(diff(before, after, "holdReasons", "SANCTIONS_MATCH")).isEqualTo(1);
        assertThat(diff(before, after, "holdReasons", "STRUCTURING")).isEqualTo(1);
        assertThat(after.get("riskHistogram").get(9).asLong()
                        - before.get("riskHistogram").get(9).asLong())
                .isEqualTo(1);
        assertThat(after.get("hourly").size()).isBetween(2, 3);
        long hourlyHeld = after.get("hourly")
                .valueStream()
                .mapToLong(h -> h.get("held").asLong())
                .sum();
        assertThat(hourlyHeld).isEqualTo(after.get("screened").get("held").asLong());
    }

    @Test
    void listsEveryCaseStatus_evenWhenEmpty() throws Exception {
        JsonNode cases = get("/api/v1/dashboard").get("cases");
        assertThat(cases.propertyNames())
                .contains("OPEN", "IN_REVIEW", "PENDING_APPROVAL", "CLEARED", "ESCALATED", "REPORT_DRAFTED");
    }

    @Test
    void refusesWindowsOutOfRange() throws Exception {
        for (String hours : new String[] {"0", "721", "x"}) {
            var response = send("/api/v1/dashboard?hours=" + hours);
            assertThat(response.statusCode()).as(hours).isEqualTo(400);
        }
    }

    private void decision(String outcome, String reasons, String risk, Instant at) {
        jdbc.sql("insert into screening_decision (id, payment_id, outcome, hold_reasons, list_versions,"
                        + " rule_version, model_version, risk_score, decided_at)"
                        + " values (?, ?, ?, ?::text[], '{OFAC_SDN#1}', 'thresholds-v2', 'none', ?, ?)")
                .params(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        outcome,
                        reasons,
                        new BigDecimal(risk),
                        Timestamp.from(at))
                .update();
    }

    private static long diff(JsonNode before, JsonNode after, String group, String key) {
        return value(after, group, key) - value(before, group, key);
    }

    private static long value(JsonNode n, String group, String key) {
        JsonNode v = n.get(group).get(key);
        return v == null || v.isNull() ? 0 : v.asLong();
    }

    private JsonNode get(String path) throws Exception {
        var response = send(path);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private HttpResponse<String> send(String path) throws Exception {
        return http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Authorization", "Bearer " + TestJwts.user("supervisor1", "supervisor"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
