package com.rased.cases;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.PostgresTestcontainer;
import com.rased.TestJwts;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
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

/** {@code GET /api/v1/entities/graph} against real PostgreSQL, from stored payments and decisions. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class EntityGraphIT {

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void party_showsItsPayments_counterparties_accounts_andListHits() throws Exception {
        String tag = "Graph" + UUID.randomUUID().toString().substring(0, 8);
        String payer = tag + " Payer";
        UUID passed = payment(payer, "TN59 •••• 1111", tag + " First Payee", "FR76 •••• 2222", "PASS");
        UUID held = payment(payer, "TN59 •••• 1111", tag + " Second Payee", "DE89 •••• 3333", "HOLD");

        JsonNode g = get("/api/v1/entities/graph?kind=PARTY&key=" + encode(payer.toUpperCase()));

        assertThat(g.get("focus").asString()).isEqualTo("party:" + payer.toLowerCase());
        List<String> ids =
                g.get("nodes").valueStream().map(n -> n.get("id").asString()).toList();
        assertThat(ids)
                .contains(
                        "party:" + payer.toLowerCase(),
                        "party:" + (tag + " First Payee").toLowerCase(),
                        "party:" + (tag + " Second Payee").toLowerCase(),
                        "payment:" + passed,
                        "payment:" + held,
                        "account:TN59 •••• 1111",
                        "country:TN",
                        "listed:OFAC_SDN#1:SDN-1001");
        assertThat(ids.stream().filter(i -> i.equals("account:TN59 •••• 1111"))).hasSize(1);
        JsonNode heldNode = g.get("nodes")
                .valueStream()
                .filter(n -> n.get("id").asString().equals("payment:" + held))
                .findFirst()
                .orElseThrow();
        assertThat(heldNode.get("props").get("outcome").asString()).isEqualTo("HOLD");
        assertThat(g.get("edges").valueStream().map(e -> e.get("relation").asString()))
                .contains(
                        "OWNS_ACCOUNT",
                        "INITIATED_TRANSACTION",
                        "RECEIVED_TRANSACTION",
                        "LOCATED_IN",
                        "MATCHED_SANCTIONS_ENTITY");
        assertThat(g.get("truncated").asBoolean()).isFalse();
    }

    @Test
    void payment_andAccount_areStartingPointsToo() throws Exception {
        String tag = "Graph" + UUID.randomUUID().toString().substring(0, 8);
        UUID id = payment(tag + " A", "TN59 •••• 9" + tag.substring(5, 8), tag + " B", "FR76 •••• 0000", "PASS");

        JsonNode byPayment = get("/api/v1/entities/graph?kind=PAYMENT&key=" + id);
        assertThat(byPayment
                        .get("nodes")
                        .valueStream()
                        .filter(n -> n.get("type").asString().equals("payment")))
                .hasSize(1);

        JsonNode byAccount =
                get("/api/v1/entities/graph?kind=ACCOUNT&key=" + encode("TN59 •••• 9" + tag.substring(5, 8)));
        assertThat(byAccount.get("nodes").valueStream().map(n -> n.get("id").asString()))
                .contains("payment:" + id);
    }

    @Test
    void unknownKind_orMissingKey_is400() throws Exception {
        assertThat(send("/api/v1/entities/graph?kind=SHIP&key=x").statusCode()).isEqualTo(400);
        assertThat(send("/api/v1/entities/graph?kind=PARTY").statusCode()).isEqualTo(400);
        assertThat(send("/api/v1/entities/graph?kind=PAYMENT&key=not-a-uuid").statusCode())
                .isEqualTo(400);
    }

    private UUID payment(String debtor, String debtorAccount, String creditor, String creditorAccount, String outcome) {
        UUID paymentId = UUID.randomUUID();
        Instant at = Instant.now();
        jdbc.sql("insert into payment (id, idempotency_key, body_hash, end_to_end_id, debtor_name,"
                        + " debtor_account_masked, debtor_country, creditor_name, creditor_account_masked,"
                        + " creditor_country, amount, currency, channel, received_at)"
                        + " values (?, ?, ?, ?, ?, ?, 'TN', ?, ?, 'FR', 900, 'TND', 'TRANSFER', ?)")
                .params(
                        paymentId,
                        "key-" + paymentId,
                        "0".repeat(64),
                        "E2E-" + paymentId,
                        debtor,
                        debtorAccount,
                        creditor,
                        creditorAccount,
                        Timestamp.from(at))
                .update();
        UUID decisionId = UUID.randomUUID();
        boolean hold = outcome.equals("HOLD");
        jdbc.sql("insert into screening_decision (id, payment_id, outcome, hold_reasons, list_versions,"
                        + " rule_version, model_version, risk_score, decided_at)"
                        + " values (?, ?, ?, ?::text[], '{OFAC_SDN#1}', 'thresholds-v2', 'none', ?, ?)")
                .params(
                        decisionId,
                        paymentId,
                        outcome,
                        hold ? "{SANCTIONS_MATCH}" : "{}",
                        hold ? 0.91 : 0.1,
                        Timestamp.from(at))
                .update();
        if (hold) {
            jdbc.sql("insert into decision_evidence (id, decision_id, position, party, list_version, list_entry_ref,"
                            + " matched_name, matched_tokens, matcher_scores, name_score, adjustments, final_score, hit)"
                            + " values (?, ?, 0, 'DEBTOR', 'OFAC_SDN#1', 'SDN-1001', 'Listed Person', '{listed}',"
                            + " '{\"JARO_WINKLER\": 0.95}'::jsonb, 0.96, '[]'::jsonb, 0.91, true)")
                    .params(UUID.randomUUID(), decisionId)
                    .update();
        }
        return paymentId;
    }

    private JsonNode get(String path) throws Exception {
        var response = send(path);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private HttpResponse<String> send(String path) throws Exception {
        return http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Authorization", "Bearer " + TestJwts.user("analyst1", "analyst"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
