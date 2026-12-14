package com.rased.cases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
 * TC-16, TC-17 and TC-36 (US-14, US-15) through the real API and PostgreSQL: clear and escalate
 * need a comment, risky actions wait for a second person, the maker can't approve their own, the
 * database refuses it too, and every step lands in the audit chain with the people involved.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class CaseActionsIT {

    static final String ANALYST = TestJwts.user("analyst1", "analyst");
    static final String SUPERVISOR_1 = TestJwts.user("supervisor1", "supervisor");
    static final String SUPERVISOR_2 = TestJwts.user("supervisor2", "supervisor");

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
    void lowRiskClear_closesTheCase_andIsAudited() throws Exception { // AC-US-14.2
        UUID caseId = openCase("0.7000");

        var r = post(
                "/api/v1/cases/" + caseId + "/actions", "{\"action\":\"CLEAR\",\"comment\":\"Namesake.\"}", ANALYST);

        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        assertThat(json.readTree(r.body()).get("status").asString()).isEqualTo("CLEARED");
        JsonNode audit = awaitAudit("CASE_CLEAR", caseId);
        assertThat(audit.get("actor").asString()).isEqualTo("analyst1");
        assertThat(audit.get("payload").asString())
                .contains("\"commentSha256\"")
                .doesNotContain("Namesake");
    }

    @Test
    void actionWithoutComment_is400_andChangesNothing() throws Exception { // AC-US-14.1
        UUID caseId = openCase("0.7000");

        var r = post("/api/v1/cases/" + caseId + "/actions", "{\"action\":\"CLEAR\",\"comment\":\"  \"}", ANALYST);

        assertThat(r.statusCode()).isEqualTo(400);
        assertThat(r.body()).contains("problems/comment-required");
        assertThat(status(caseId)).isEqualTo("OPEN");
    }

    @Test
    void riskyEscalation_needsAnotherSupervisor_notTheMaker() throws Exception { // AC-US-15.1..3
        UUID caseId = openCase("0.9500");

        var proposed = post(
                "/api/v1/cases/" + caseId + "/actions",
                "{\"action\":\"ESCALATE\",\"comment\":\"Birth year and nationality match.\"}",
                SUPERVISOR_1);
        assertThat(proposed.statusCode()).as(proposed.body()).isEqualTo(200);
        JsonNode answer = json.readTree(proposed.body());
        assertThat(answer.get("status").asString()).isEqualTo("PENDING_APPROVAL");
        String approvalId = answer.get("approvalId").asString();

        var queue = get("/api/v1/approvals", SUPERVISOR_2);
        assertThat(queue.body()).contains(approvalId, "supervisor1", "Birth year and nationality match.");

        var own = post("/api/v1/approvals/" + approvalId, "{\"result\":\"APPROVE\",\"comment\":\"ok\"}", SUPERVISOR_1);
        assertThat(own.statusCode()).isEqualTo(403);
        assertThat(own.body()).contains("problems/four-eyes-violation");
        assertThat(status(caseId)).isEqualTo("PENDING_APPROVAL");

        var other = post(
                "/api/v1/approvals/" + approvalId, "{\"result\":\"APPROVE\",\"comment\":\"Agreed.\"}", SUPERVISOR_2);
        assertThat(other.statusCode()).as(other.body()).isEqualTo(200);
        assertThat(status(caseId)).isEqualTo("ESCALATED");

        JsonNode audit = awaitAudit("APPROVAL_APPROVE", caseId);
        assertThat(audit.get("actor").asString()).isEqualTo("supervisor2");
        assertThat(audit.get("payload").asString())
                .contains("\"maker\":\"supervisor1\"", "\"checker\":\"supervisor2\"");

        var again =
                post("/api/v1/approvals/" + approvalId, "{\"result\":\"REJECT\",\"comment\":\"late\"}", SUPERVISOR_2);
        assertThat(again.statusCode()).isEqualTo(409);
    }

    @Test
    void analystCannotSeeOrDecideApprovals() throws Exception {
        assertThat(get("/api/v1/approvals", ANALYST).statusCode()).isEqualTo(403);
    }

    @Test
    void actingOnAClosedCase_is409() throws Exception {
        UUID caseId = openCase("0.6000");
        post("/api/v1/cases/" + caseId + "/actions", "{\"action\":\"CLEAR\",\"comment\":\"Namesake.\"}", ANALYST);

        var r = post("/api/v1/cases/" + caseId + "/actions", "{\"action\":\"ESCALATE\",\"comment\":\"Hmm.\"}", ANALYST);

        assertThat(r.statusCode()).isEqualTo(409);
        assertThat(r.body()).contains("problems/invalid-transition");
    }

    @Test
    void database_refusesSelfApproval_andChangingADecision() throws Exception { // TC-36
        UUID caseId = openCase("0.9000");
        String approvalId = json.readTree(post(
                                "/api/v1/cases/" + caseId + "/actions",
                                "{\"action\":\"ESCALATE\",\"comment\":\"Match.\"}",
                                ANALYST)
                        .body())
                .get("approvalId")
                .asString();
        UUID id = UUID.fromString(approvalId);

        assertThatThrownBy(() -> jdbc.sql("update approval set checker = maker, result = 'APPROVE', comment = 'x',"
                                + " decided_at = now() where id = ?")
                        .param(id)
                        .update())
                .rootCause()
                .hasMessageContaining("approval_four_eyes");
        post("/api/v1/approvals/" + approvalId, "{\"result\":\"REJECT\",\"comment\":\"Check again.\"}", SUPERVISOR_1);
        assertThatThrownBy(() -> jdbc.sql("update approval set result = 'APPROVE' where id = ?")
                        .param(id)
                        .update())
                .rootCause()
                .hasMessageContaining("is final");
        assertThatThrownBy(() -> jdbc.sql("delete from case_action where case_id = ?")
                        .param(caseId)
                        .update())
                .rootCause()
                .hasMessageContaining("immutable");
    }

    private UUID openCase(String risk) {
        var d = new DecisionMade(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "HOLD",
                List.of("SANCTIONS_MATCH"),
                risk,
                List.of("OFAC_SDN#1"),
                "thresholds-v2",
                "none",
                "rules-v1",
                Instant.now(),
                List.of(),
                List.of());
        tx.executeWithoutResult(s -> events.publishEvent(d));
        return await().atMost(Duration.ofSeconds(10))
                .until(
                        () -> jdbc.sql("select id from review_case where decision_id = ?")
                                .param(d.decisionId())
                                .query(UUID.class)
                                .optional()
                                .orElse(null),
                        id -> id != null);
    }

    private String status(UUID caseId) {
        return jdbc.sql("select status from review_case where id = ?")
                .param(caseId)
                .query(String.class)
                .single();
    }

    private JsonNode awaitAudit(String eventType, UUID caseId) throws Exception {
        String row = await().atMost(Duration.ofSeconds(10))
                .until(
                        () -> jdbc.sql("select json_build_object('actor', actor, 'payload', payload::text)::text"
                                        + " from audit_entry where event_type = ? and payload->>'caseId' = ?")
                                .params(eventType, caseId.toString())
                                .query(String.class)
                                .optional()
                                .orElse(null),
                        r -> r != null);
        return json.readTree(row);
    }

    private HttpResponse<String> post(String path, String body, String token) throws Exception {
        return http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Authorization", "Bearer " + token)
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
