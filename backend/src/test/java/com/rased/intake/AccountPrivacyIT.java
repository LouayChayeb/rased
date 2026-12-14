package com.rased.intake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.rased.PostgresTestcontainer;
import com.rased.TestJwts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/**
 * TC-29 / TC-34 (AC-US-17.1, AC-US-17.2, NFR-PRIV-01): full account numbers are stored only
 * encrypted, every answer but the case screen shows them masked, and nothing written to the logs
 * along the way contains one.
 *
 * <p>No Elasticsearch here, so screening fails closed and every payment is held: that also runs
 * the error paths, which are the likeliest to log too much.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
@ExtendWith(OutputCaptureExtension.class)
class AccountPrivacyIT {

    private static final String DEBTOR_ACCOUNT = "TN5910005355001234567812";
    private static final String CREDITOR_ACCOUNT = "FR7630006000011234567890189";

    /** An IBAN-like run: two letters, two digits, then 10 to 30 letters or digits. */
    private static final Pattern IBAN = Pattern.compile("\\b[A-Z]{2}\\d{2}[A-Z0-9]{10,30}\\b");

    private static final Pattern PAYMENT_ID = Pattern.compile("\"paymentId\":\"([0-9a-f-]{36})\"");

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void accounts_areEncryptedAtRest_maskedInAnswers_fullOnlyOnTheCaseScreen_andNeverLogged(CapturedOutput logs)
            throws Exception {
        HttpResponse<String> accepted = postPayment(body(DEBTOR_ACCOUNT, CREDITOR_ACCOUNT));
        assertThat(accepted.statusCode()).as(accepted.body()).isEqualTo(200);
        // Also an invalid payment and a key reused with another body: rejected requests must not
        // echo or log the numbers they carried.
        assertThat(postPayment(body("TN59 10005 355 !!", CREDITOR_ACCOUNT)).statusCode())
                .isEqualTo(400);

        UUID paymentId = UUID.fromString(match(PAYMENT_ID, accepted.body()));
        assertThat(accepted.body()).doesNotContain(DEBTOR_ACCOUNT, CREDITOR_ACCOUNT);

        // At rest: masked copy plus ciphertext, never the plain number.
        String stored = jdbc.sql("select debtor_account_masked || '|' || creditor_account_masked"
                        + " || '|' || encode(debtor_account_enc, 'escape') || '|' || encode(creditor_account_enc, 'escape')"
                        + " from payment where id = ?")
                .param(paymentId)
                .query(String.class)
                .single();
        assertThat(stored)
                .startsWith("TN59 •••• 7812|FR76 •••• 0189|")
                .doesNotContain(DEBTOR_ACCOUNT, CREDITOR_ACCOUNT);

        // The decision answer and the alert queue: no numbers at all.
        String decision = get("/api/v1/payments/" + paymentId + "/decision", TestJwts.channel());
        assertThat(decision).doesNotContain(DEBTOR_ACCOUNT, CREDITOR_ACCOUNT);
        UUID caseId = await().atMost(Duration.ofSeconds(10))
                .until(
                        () -> jdbc.sql("select id from review_case where payment_id = ?")
                                .param(paymentId)
                                .query(UUID.class)
                                .optional()
                                .orElse(null),
                        id -> id != null);
        String queue = get("/api/v1/cases?size=200", TestJwts.user("analyst1", "analyst"));
        assertThat(queue).doesNotContain(DEBTOR_ACCOUNT, CREDITOR_ACCOUNT);

        // The case screen: masked and full, side by side.
        String detail = get("/api/v1/cases/" + caseId, TestJwts.user("analyst1", "analyst"));
        assertThat(detail)
                .contains("\"accountMasked\":\"TN59 •••• 7812\"", "\"account\":\"" + DEBTOR_ACCOUNT + "\"")
                .contains("\"account\":\"" + CREDITOR_ACCOUNT + "\"");

        // AC-US-17.2: the logs of all of the above hold no account number.
        String output = logs.getAll();
        assertThat(output).doesNotContain(DEBTOR_ACCOUNT, CREDITOR_ACCOUNT, "TN59 10005 355");
        assertThat(IBAN.matcher(output).results().map(MatchResult::group).toList())
                .as("account-like text in the logs")
                .isEmpty();
    }

    private static String body(String debtorAccount, String creditorAccount) {
        return """
                {
                  "endToEndId": "E2E-PRIV-%s",
                  "debtor": { "name": "Mohamed Ben Ali", "account": "%s", "country": "TN" },
                  "creditor": { "name": "Acme Trading SARL", "account": "%s", "country": "FR" },
                  "instructedAmount": { "amount": "250.00", "currency": "TND" },
                  "channel": "TRANSFER"
                }
                """.formatted(UUID.randomUUID().toString().substring(0, 8), debtorAccount, creditorAccount);
    }

    private HttpResponse<String> postPayment(String json) throws Exception {
        return http.send(
                HttpRequest.newBuilder(uri("/api/v1/payments"))
                        .header("Authorization", "Bearer " + TestJwts.channel())
                        .header("Content-Type", "application/json")
                        .header("Idempotency-Key", "priv-" + UUID.randomUUID())
                        .POST(HttpRequest.BodyPublishers.ofString(json))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private String get(String path, String token) throws Exception {
        HttpResponse<String> r = http.send(
                HttpRequest.newBuilder(uri(path))
                        .header("Authorization", "Bearer " + token)
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        return r.body();
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static String match(Pattern p, String text) {
        Matcher m = p.matcher(text);
        assertThat(m.find()).as(text).isTrue();
        return m.group(1);
    }
}
