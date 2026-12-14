package com.rased.intake.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.SimpleRequest;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.atlassian.oai.validator.report.ValidationReport;
import com.rased.PostgresTestcontainer;
import com.rased.TestJwts;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/**
 * TC-05, TC-07, TC-08 over real HTTP and PostgreSQL. Every request and answer is also checked
 * against {@code api/openapi.yaml} (AC-US-05.4), so the code and the contract can't drift apart.
 *
 * <p>No list is published in this test, so every valid payment is held with {@code
 * SCREENING_UNAVAILABLE}: the fail-closed path. Screening against real lists is in {@code
 * ScreeningIT}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class PaymentApiIT {

    /** A payment channel's token (client credentials, realm role channel). */
    private static final String BEARER = "Bearer " + TestJwts.channel();

    private static final String PATH = "/api/v1/payments";
    private static final OpenApiInteractionValidator CONTRACT = contract();
    private static final Pattern PAYMENT_ID = Pattern.compile("\"paymentId\":\"([0-9a-f-]{36})\"");

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    private final HttpClient http = HttpClient.newHttpClient();

    static String body(String creditorName, String amount) {
        return """
                {
                  "endToEndId": "E2E-2026-000123",
                  "debtor": { "name": "Mohamed Ben Ali", "account": "TN5904018104004942712345", "country": "TN",
                              "customerId": "C-1001" },
                  "creditor": { "name": "%s", "account": "AE070331234567890123456", "country": "AE" },
                  "instructedAmount": { "amount": "%s", "currency": "TND" },
                  "remittanceInformation": "Invoice 2026-17",
                  "channel": "TRANSFER",
                  "requestedExecutionDate": "2026-03-03"
                }
                """.formatted(creditorName, amount);
    }

    @Test
    void validPayment_getsADecision_withVersions() throws Exception { // AC-US-05.1
        HttpResponse<String> r = post(key(), body("Acme Trading SARL", "4900.000"), true);

        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(r.body())
                .contains("\"outcome\":\"HOLD\"")
                .contains("\"holdReasons\":[\"SCREENING_UNAVAILABLE\"]")
                .contains("\"riskScore\":\"1.0000\"")
                .contains("\"rules\":\"thresholds-v")
                .contains("\"model\":\"none\"")
                .doesNotContain("TN5904018104004942712345");
        assertThat(r.headers().firstValue("X-Correlation-Id")).isPresent();
    }

    @Test
    void noToken_is401_andNothingIsScreened() throws Exception { // AC-US-05.3
        String key = key();
        HttpResponse<String> r = http.send(
                HttpRequest.newBuilder(uri(PATH))
                        .header("Content-Type", "application/json")
                        .header("Idempotency-Key", key)
                        .POST(HttpRequest.BodyPublishers.ofString(body("Acme Trading SARL", "4900.000")))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(r.statusCode()).isEqualTo(401);
        assertValid(CONTRACT.validateResponse(PATH, Request.Method.POST, response(r)));
        assertThat(jdbc.sql("select count(*) from payment where idempotency_key = ?")
                        .param(key)
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    void samePaymentFiveTimes_givesOneDecision_andFiveIdenticalAnswers() throws Exception { // AC-US-07.1
        String key = key();
        Set<String> bodies = new HashSet<>();
        for (int i = 0; i < 5; i++) {
            HttpResponse<String> r = post(key, body("Acme Trading SARL", "4900.000"), true);
            assertThat(r.statusCode()).isEqualTo(200);
            bodies.add(r.body());
        }

        assertThat(bodies).hasSize(1);
        String paymentId = paymentId(bodies.iterator().next());
        assertThat(count("select count(*) from payment where idempotency_key = ?", key))
                .isEqualTo(1);
        assertThat(count("select count(*) from screening_decision where payment_id = ?::uuid", paymentId))
                .isEqualTo(1);
    }

    @Test
    void sameKey_differentBody_is409() throws Exception { // AC-US-07.2
        String key = key();
        post(key, body("Acme Trading SARL", "4900.000"), true);

        HttpResponse<String> r = post(key, body("Acme Trading SARL", "4901.000"), true);

        assertThat(r.statusCode()).isEqualTo(409);
        assertThat(r.headers().firstValue("Content-Type"))
                .hasValueSatisfying(ct -> assertThat(ct).startsWith("application/problem+json"));
        assertThat(r.body()).contains("/problems/idempotency-key-reused").contains("\"correlationId\"");
    }

    @Test
    void missingCreditorName_orNegativeAmount_is400_andNothingIsScreened() throws Exception { // AC-US-05.2
        long before = count("select count(*) from screening_decision");
        String key = key();

        HttpResponse<String> r = post(key, body("", "-10.000"), false);

        assertThat(r.statusCode()).isEqualTo(400);
        assertThat(r.body())
                .contains("/problems/validation")
                .contains("\"field\":\"creditor.name\"")
                .contains("\"field\":\"instructedAmount.amount\"");
        assertThat(count("select count(*) from payment where idempotency_key = ?", key))
                .isZero();
        assertThat(count("select count(*) from screening_decision")).isEqualTo(before);
    }

    @Test
    void missingIdempotencyKey_unknownField_orBrokenJson_is400() throws Exception {
        assertThat(post(null, body("Acme", "1.000"), false).statusCode()).isEqualTo(400);
        assertThat(post(key(), body("Acme", "1.000").replace("\"channel\"", "\"chanel\""), false)
                        .statusCode())
                .isEqualTo(400);
        HttpResponse<String> broken = post(key(), "{ not json", false);
        assertThat(broken.statusCode()).isEqualTo(400);
        assertThat(broken.body()).doesNotContain("not json");
    }

    @Test
    void storedDecision_canBeRead_unknownIdIs404() throws Exception {
        HttpResponse<String> posted = post(key(), body("Acme Trading SARL", "10.000"), true);
        String paymentId = paymentId(posted.body());

        HttpResponse<String> read = get(PATH + "/" + paymentId + "/decision");
        HttpResponse<String> missing = get(PATH + "/" + UUID.randomUUID() + "/decision");

        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(read.body()).isEqualTo(posted.body());
        assertThat(missing.statusCode()).isEqualTo(404);
    }

    @Test
    void callerCorrelationId_isReturned_unsafeOneIsReplaced() throws Exception {
        var safe = http.send(
                HttpRequest.newBuilder(uri(PATH + "/" + UUID.randomUUID() + "/decision"))
                        .header("X-Correlation-Id", "c-7f3a")
                        .header("Authorization", BEARER)
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        var unsafe = http.send(
                HttpRequest.newBuilder(uri(PATH + "/" + UUID.randomUUID() + "/decision"))
                        .header("X-Correlation-Id", "bad value\twith tab")
                        .header("Authorization", BEARER)
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(safe.headers().firstValue("X-Correlation-Id")).contains("c-7f3a");
        assertThat(safe.body()).contains("\"correlationId\":\"c-7f3a\"");
        assertThat(unsafe.headers().firstValue("X-Correlation-Id").orElseThrow())
                .isNotEqualTo("bad value\twith tab");
    }

    private HttpResponse<String> post(String key, String json, boolean requestFollowsContract)
            throws IOException, InterruptedException {
        var builder = HttpRequest.newBuilder(uri(PATH))
                .header("Content-Type", "application/json")
                .header("Authorization", BEARER)
                .POST(HttpRequest.BodyPublishers.ofString(json));
        var contractRequest = SimpleRequest.Builder.post(PATH)
                .withContentType("application/json")
                .withHeader("Authorization", BEARER)
                .withBody(json);
        if (key != null) {
            builder.header("Idempotency-Key", key);
            contractRequest.withHeader("Idempotency-Key", key);
        }
        if (requestFollowsContract) {
            assertValid(CONTRACT.validateRequest(contractRequest.build()));
        }
        HttpResponse<String> r = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        assertValid(CONTRACT.validateResponse(PATH, Request.Method.POST, response(r)));
        return r;
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(
                HttpRequest.newBuilder(uri(path))
                        .header("Authorization", BEARER)
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertValid(CONTRACT.validateResponse(path, Request.Method.GET, response(r)));
        return r;
    }

    private static SimpleResponse response(HttpResponse<String> r) {
        return SimpleResponse.Builder.status(r.statusCode())
                .withContentType(r.headers().firstValue("Content-Type").orElse("application/json"))
                .withBody(r.body())
                .build();
    }

    private static void assertValid(ValidationReport report) {
        assertThat(report.getMessages()).as("matches api/openapi.yaml").isEmpty();
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private long count(String sql, Object... params) {
        var spec = jdbc.sql(sql);
        for (Object p : params) {
            spec = spec.param(p);
        }
        return spec.query(Long.class).single();
    }

    private static String key() {
        return "it-" + UUID.randomUUID();
    }

    private static String paymentId(String body) {
        Matcher m = PAYMENT_ID.matcher(body.replace(" ", ""));
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    private static OpenApiInteractionValidator contract() {
        try {
            return OpenApiInteractionValidator.createForInlineApiSpecification(
                            Files.readString(Path.of("../api/openapi.yaml")))
                    .build();
        } catch (IOException e) {
            throw new IllegalStateException("api/openapi.yaml not found", e);
        }
    }
}
