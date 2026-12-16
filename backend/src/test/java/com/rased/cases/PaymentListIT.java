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
import java.time.temporal.ChronoUnit;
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

/**
 * {@code GET /api/v1/payments} against real PostgreSQL: newest first, filters by outcome, time and
 * text, and never the full account number. Other tests share the database, so each test finds its
 * own rows by a unique name.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class PaymentListIT {

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void listsOwnPayments_newestFirst_withOutcomeAndMaskedAccounts() throws Exception {
        String tag = tag();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        UUID older = store(tag + " Older", "PASS", "0.1000", now.minusSeconds(60));
        UUID newer = store(tag + " Newer", "HOLD", "0.9100", now);

        JsonNode page = get("/api/v1/payments?q=" + encode(tag));

        assertThat(page.get("total").asLong()).isEqualTo(2);
        List<String> ids = page.get("items")
                .valueStream()
                .map(i -> i.get("paymentId").asString())
                .toList();
        assertThat(ids).containsExactly(newer.toString(), older.toString());
        JsonNode first = page.get("items").get(0);
        assertThat(first.get("outcome").asString()).isEqualTo("HOLD");
        assertThat(first.get("riskScore").asString()).isEqualTo("0.9100");
        assertThat(first.get("holdReasons").get(0).asString()).isEqualTo("SANCTIONS_MATCH");
        assertThat(first.get("amount").asString()).isEqualTo("1500.5");
        assertThat(first.get("debtor").get("accountMasked").asString()).isEqualTo("TN59 •••• 1234");
        assertThat(first.get("debtor").has("account")).isFalse();
    }

    @Test
    void filtersByOutcomeAndTime() throws Exception {
        String tag = tag();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        UUID pass = store(tag + " Pass", "PASS", "0.1000", now.minusSeconds(3600));
        UUID hold = store(tag + " Hold", "HOLD", "0.8800", now);

        assertThat(ids("/api/v1/payments?outcome=HOLD&q=" + encode(tag))).containsExactly(hold.toString());
        assertThat(ids("/api/v1/payments?outcome=PASS&q=" + encode(tag))).containsExactly(pass.toString());
        String from = now.minusSeconds(60).toString();
        assertThat(ids("/api/v1/payments?from=" + from + "&q=" + encode(tag))).containsExactly(hold.toString());
    }

    @Test
    void unknownText_givesAnEmptyPage() throws Exception {
        JsonNode page = get("/api/v1/payments?q=" + encode(tag()));
        assertThat(page.get("total").asLong()).isZero();
        assertThat(page.get("items").size()).isZero();
    }

    @Test
    void badFilters_are400() throws Exception {
        for (String query : List.of("outcome=MAYBE", "size=0", "size=201", "from=yesterday")) {
            var response = send("/api/v1/payments?" + query);
            assertThat(response.statusCode()).as(query).isEqualTo(400);
            assertThat(response.body()).contains("problems/validation");
        }
    }

    private UUID store(String debtor, String outcome, String risk, Instant at) {
        UUID paymentId = UUID.randomUUID();
        jdbc.sql("insert into payment (id, idempotency_key, body_hash, end_to_end_id, debtor_name,"
                        + " debtor_account_masked, debtor_country, creditor_name, creditor_account_masked,"
                        + " creditor_country, amount, currency, channel, received_at)"
                        + " values (?, ?, ?, ?, ?, 'TN59 •••• 1234', 'TN', 'Acme Trading SARL', 'FR76 •••• 5678',"
                        + " 'FR', 1500.50, 'TND', 'TRANSFER', ?)")
                .params(paymentId, "key-" + paymentId, "0".repeat(64), "E2E-" + paymentId, debtor, Timestamp.from(at))
                .update();
        jdbc.sql("insert into screening_decision (id, payment_id, outcome, hold_reasons, list_versions,"
                        + " rule_version, model_version, risk_score, decided_at)"
                        + " values (?, ?, ?, ?::text[], '{OFAC_SDN#1}', 'thresholds-v2', 'none', ?, ?)")
                .params(
                        UUID.randomUUID(),
                        paymentId,
                        outcome,
                        outcome.equals("HOLD") ? "{SANCTIONS_MATCH}" : "{}",
                        new java.math.BigDecimal(risk),
                        Timestamp.from(at))
                .update();
        return paymentId;
    }

    private List<String> ids(String path) throws Exception {
        return get(path)
                .get("items")
                .valueStream()
                .map(i -> i.get("paymentId").asString())
                .toList();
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

    private static String tag() {
        return "List" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
