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
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
 * US-16 (FR-CAS-05) against real PostgreSQL: the case screen brings together the payment from
 * intake, the decision and its evidence from screening, and the case's own history, with each
 * name as written and in Latin letters.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class CaseDetailIT {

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
    void detail_showsPaymentNamesEvidenceAndHistory() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID decisionId = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        storePayment(paymentId, now);
        storeDecision(decisionId, paymentId, now);
        tx.executeWithoutResult(s -> events.publishEvent(new DecisionMade(
                decisionId,
                paymentId,
                "HOLD",
                List.of("SANCTIONS_MATCH"),
                "0.9100",
                List.of("OFAC_SDN#1"),
                "thresholds-v2",
                "none",
                "rules-v1",
                now,
                List.of(),
                List.of())));
        UUID caseId = await().atMost(Duration.ofSeconds(10)).until(() -> caseFor(decisionId), id -> id != null);

        post(
                "/api/v1/cases/" + caseId + "/actions",
                "{\"action\":\"ESCALATE\",\"comment\":\"Same name and birth year as the list entry\"}",
                TestJwts.user("analyst1", "analyst"));

        JsonNode d = get("/api/v1/cases/" + caseId, TestJwts.user("analyst2", "analyst"));

        assertThat(d.get("status").asString()).isEqualTo("PENDING_APPROVAL");
        assertThat(d.get("riskScore").asString()).isEqualTo("0.9100");
        JsonNode payment = d.get("payment");
        assertThat(payment.get("amount").asString()).isEqualTo("1500.5");
        assertThat(payment.get("currency").asString()).isEqualTo("TND");
        assertThat(payment.get("debtor").get("name").asString()).isEqualTo("محمد بن علي");
        assertThat(payment.get("debtor").get("nameLatin").asString()).isEqualTo("Mhmd Bn Aly");
        assertThat(payment.get("debtor").get("accountMasked").asString()).isEqualTo("TN59 •••• 1234");
        assertThat(payment.get("debtor").get("birthYear").asInt()).isEqualTo(1971);
        assertThat(payment.get("creditor").get("nameLatin").asString()).isEqualTo("Acme Trading SARL");
        assertThat(d.get("decision").get("listVersions").get(0).asString()).isEqualTo("OFAC_SDN#1");
        assertThat(d.get("decision").get("ruleVersion").asString()).isEqualTo("thresholds-v2");

        JsonNode evidence = d.get("evidence").get(0);
        assertThat(evidence.get("party").asString()).isEqualTo("DEBTOR");
        assertThat(evidence.get("entryRef").asString()).isEqualTo("SDN-1001");
        assertThat(evidence.get("finalScore").asString()).isEqualTo("0.91");
        assertThat(evidence.get("matcherScores").get("JARO_WINKLER").asString()).isEqualTo("0.95");
        assertThat(evidence.get("adjustments").get(0).get("kind").asString()).isEqualTo("NATIONALITY_DIFFERS");
        assertThat(evidence.get("hit").asBoolean()).isTrue();

        assertThat(d.get("actions").get(0).get("action").asString()).isEqualTo("ESCALATE");
        assertThat(d.get("actions").get(0).get("actor").asString()).isEqualTo("analyst1");
        assertThat(d.get("approvals").get(0).get("maker").asString()).isEqualTo("analyst1");
        assertThat(d.get("approvals").get(0).get("result").isNull()).isTrue();
    }

    @Test
    void unknownCase_is404() throws Exception {
        var response = send(HttpRequest.newBuilder(URI.create(url("/api/v1/cases/" + UUID.randomUUID())))
                .header("Authorization", "Bearer " + TestJwts.user("analyst1", "analyst"))
                .build());
        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("problems/not-found");
    }

    private void storePayment(UUID paymentId, Instant at) {
        jdbc.sql("insert into payment (id, idempotency_key, body_hash, end_to_end_id, debtor_name,"
                        + " debtor_account_masked, debtor_country, debtor_birth_year, creditor_name,"
                        + " creditor_account_masked, creditor_country, amount, currency, channel, received_at)"
                        + " values (?, ?, ?, 'E2E-1', 'محمد بن علي', 'TN59 •••• 1234', 'TN', 1971,"
                        + " 'Acme Trading SARL', 'FR76 •••• 5678', 'FR', 1500.50, 'TND', 'TRANSFER', ?)")
                .params(paymentId, "key-" + paymentId, "0".repeat(64), Timestamp.from(at))
                .update();
    }

    private void storeDecision(UUID decisionId, UUID paymentId, Instant at) {
        jdbc.sql(
                        "insert into screening_decision (id, payment_id, outcome, hold_reasons, list_versions,"
                                + " rule_version, model_version, risk_score, decided_at)"
                                + " values (?, ?, 'HOLD', '{SANCTIONS_MATCH}', '{OFAC_SDN#1}', 'thresholds-v2', 'none', 0.91, ?)")
                .params(decisionId, paymentId, Timestamp.from(at))
                .update();
        jdbc.sql("insert into decision_evidence (id, decision_id, position, party, list_version, list_entry_ref,"
                        + " matched_name, matched_tokens, matcher_scores, name_score, adjustments, final_score, hit)"
                        + " values (?, ?, 0, 'DEBTOR', 'OFAC_SDN#1', 'SDN-1001', 'BIN aly mhmd', '{aly,mhmd}',"
                        + " '{\"JARO_WINKLER\": 0.95, \"TOKEN_SET\": 1.0}'::jsonb, 0.96,"
                        + " '[{\"kind\": \"NATIONALITY_DIFFERS\", \"delta\": -0.05, \"detail\": \"TN and SY\"}]'::jsonb,"
                        + " 0.91, true)")
                .params(UUID.randomUUID(), decisionId)
                .update();
    }

    private UUID caseFor(UUID decisionId) {
        return jdbc.sql("select id from review_case where decision_id = ?")
                .param(decisionId)
                .query(UUID.class)
                .optional()
                .orElse(null);
    }

    private JsonNode get(String path, String token) throws Exception {
        var response = send(HttpRequest.newBuilder(URI.create(url(path)))
                .header("Authorization", "Bearer " + token)
                .build());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private void post(String path, String body, String token) throws Exception {
        var response = send(HttpRequest.newBuilder(URI.create(url(path)))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }
}
