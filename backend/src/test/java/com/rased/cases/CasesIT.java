package com.rased.cases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.rased.PostgresTestcontainer;
import com.rased.TestJwts;
import com.rased.screening.api.DecisionMade;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * TC-15 (AC-US-13.1, AC-US-13.2) against real PostgreSQL: held decisions become exactly one case
 * each, passes become none, and the queue lists open cases highest risk first.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class CasesIT {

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

    @Test
    void eachHold_opensExactlyOneCase_andPassesOpenNone() {
        DecisionMade hold = decision("HOLD", "0.8800");
        DecisionMade pass = decision("PASS", "0.1000");

        publish(hold);
        publish(hold); // delivered twice
        publish(pass);

        await().atMost(Duration.ofSeconds(10)).until(() -> casesFor(hold) == 1);
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).until(() -> true);
        assertThat(casesFor(hold)).isEqualTo(1);
        assertThat(casesFor(pass)).isZero();
    }

    @Test
    void queue_isSortedByRisk_highestFirst() throws Exception {
        DecisionMade low = decision("HOLD", "0.6700");
        DecisionMade high = decision("HOLD", "0.9900");
        DecisionMade mid = decision("HOLD", "0.8000");
        List.of(low, high, mid).forEach(this::publish);
        await().atMost(Duration.ofSeconds(10)).until(() -> casesFor(low) + casesFor(high) + casesFor(mid) == 3);

        JsonNode page = get("/api/v1/cases?size=200", TestJwts.user("analyst1", "analyst"));

        List<String> ours = page.get("items")
                .valueStream()
                .filter(i -> List.of(low, high, mid).stream()
                        .anyMatch(d -> d.paymentId()
                                .toString()
                                .equals(i.get("paymentId").asString())))
                .map(i -> i.get("riskScore").asString())
                .toList();
        assertThat(ours).containsExactly("0.9900", "0.8000", "0.6700");
        List<Double> all = page.get("items")
                .valueStream()
                .map(i -> Double.parseDouble(i.get("riskScore").asString()))
                .toList();
        assertThat(all).isSortedAccordingTo((a, b) -> Double.compare(b, a));
        assertThat(page.get("items").get(0).get("status").asString()).isEqualTo("OPEN");
    }

    @Test
    void unknownStatus_is400() throws Exception {
        var response = HttpClient.newHttpClient()
                .send(
                        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/cases?status=NOPE"))
                                .header("Authorization", "Bearer " + TestJwts.user("supervisor1", "supervisor"))
                                .build(),
                        HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("problems/validation");
    }

    private DecisionMade decision(String outcome, String risk) {
        return new DecisionMade(
                UUID.randomUUID(),
                UUID.randomUUID(),
                outcome,
                outcome.equals("HOLD") ? List.of("SANCTIONS_MATCH") : List.of(),
                risk,
                List.of("OFAC_SDN#1"),
                "thresholds-v2",
                "none",
                "rules-v1",
                Instant.now(),
                List.of(),
                List.of());
    }

    private void publish(DecisionMade d) {
        tx.executeWithoutResult(s -> events.publishEvent(d));
    }

    private long casesFor(DecisionMade d) {
        return jdbc.sql("select count(*) from review_case where decision_id = ?")
                .param(d.decisionId())
                .query(Long.class)
                .single();
    }

    private JsonNode get(String path, String token) throws Exception {
        var response = HttpClient.newHttpClient()
                .send(
                        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                                .header("Authorization", "Bearer " + token)
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body());
    }
}
