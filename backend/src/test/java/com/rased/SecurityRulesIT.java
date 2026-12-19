package com.rased;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * TC-37 (AC-US-05.3, AC-US-26.2): every endpoint against every kind of caller, through the real
 * security filters. Allowed calls may still fail for other reasons (an empty payment is a 400),
 * so "allowed" here means "neither 401 nor 403".
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class SecurityRulesIT {

    private static final String ALLOWED = "allowed";

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    enum Caller {
        NONE(null),
        ANALYST(TestJwts.user("analyst1", "analyst")),
        SUPERVISOR(TestJwts.user("supervisor1", "supervisor")),
        ADMIN(TestJwts.user("admin1", "admin")),
        CHANNEL(TestJwts.channel());

        final String token;

        Caller(String token) {
            this.token = token;
        }
    }

    record Call(String method, String path) {
        @Override
        public String toString() {
            return method + " " + path;
        }
    }

    static final Call PAY = new Call("POST", "/api/v1/payments");
    static final Call PAYMENTS = new Call("GET", "/api/v1/payments");
    static final Call DASHBOARD = new Call("GET", "/api/v1/dashboard");
    static final Call ENTITY_GRAPH = new Call("GET", "/api/v1/entities/graph?kind=PARTY&key=x");
    static final Call DECISION = new Call("GET", "/api/v1/payments/" + UUID.randomUUID() + "/decision");
    static final Call CASES = new Call("GET", "/api/v1/cases");
    static final Call CASE_ACTION = new Call("POST", "/api/v1/cases/" + UUID.randomUUID() + "/actions");
    static final Call EXPLAIN = new Call("POST", "/api/v1/cases/" + UUID.randomUUID() + "/assistant/explain");
    static final Call DRAFT_REPORT = new Call("POST", "/api/v1/cases/" + UUID.randomUUID() + "/assistant/draft-report");
    static final Call REPORT_DRAFT = new Call("GET", "/api/v1/cases/" + UUID.randomUUID() + "/report-draft");
    static final Call SAVE_REPORT_DRAFT = new Call("PUT", "/api/v1/cases/" + UUID.randomUUID() + "/report-draft");
    static final Call CASE_DETAIL = new Call("GET", "/api/v1/cases/" + UUID.randomUUID());
    static final Call APPROVALS = new Call("GET", "/api/v1/approvals");
    static final Call APPROVE = new Call("POST", "/api/v1/approvals/" + UUID.randomUUID());
    static final Call LIST_VERSIONS = new Call("GET", "/api/v1/lists/versions");
    static final Call LIST_ENTRIES = new Call("GET", "/api/v1/lists/versions/OFAC_SDN%231/entries");
    static final Call LIST_REFRESH = new Call("POST", "/api/v1/lists/refresh");
    static final Call AUDIT_ENTRIES = new Call("GET", "/api/v1/audit/entries");
    static final Call AUDIT_TYPES = new Call("GET", "/api/v1/audit/event-types");
    static final Call AUDIT_VERIFY = new Call("POST", "/api/v1/audit/verify");
    static final Call LABELS = new Call("GET", "/api/v1/cases/export/labels");
    static final Call REPLAY = new Call("POST", "/api/v1/decisions/" + UUID.randomUUID() + "/replay");
    static final Call SYSTEM_HEALTH = new Call("GET", "/api/v1/system/health");
    static final Call UNKNOWN = new Call("GET", "/api/v1/nothing-here");

    /** The role table (STAKEHOLDERS_AND_PERSONAS, API_SPECIFICATION): expected answer per caller. */
    static Stream<Arguments> table() {
        return Stream.of(
                        row(PAY, "401", "403", "403", "403", ALLOWED),
                        row(DECISION, "401", "403", "403", "403", ALLOWED),
                        row(PAYMENTS, "401", ALLOWED, ALLOWED, "403", "403"),
                        row(DASHBOARD, "401", ALLOWED, ALLOWED, "403", "403"),
                        row(ENTITY_GRAPH, "401", ALLOWED, ALLOWED, "403", "403"),
                        row(CASES, "401", ALLOWED, ALLOWED, "403", "403"),
                        row(CASE_DETAIL, "401", ALLOWED, ALLOWED, "403", "403"),
                        row(CASE_ACTION, "401", ALLOWED, ALLOWED, "403", "403"),
                        row(EXPLAIN, "401", ALLOWED, ALLOWED, "403", "403"),
                        row(DRAFT_REPORT, "401", ALLOWED, "403", "403", "403"),
                        row(REPORT_DRAFT, "401", ALLOWED, ALLOWED, "403", "403"),
                        row(SAVE_REPORT_DRAFT, "401", ALLOWED, "403", "403", "403"),
                        row(APPROVALS, "401", "403", ALLOWED, "403", "403"),
                        row(APPROVE, "401", "403", ALLOWED, "403", "403"),
                        row(LIST_VERSIONS, "401", "403", "403", ALLOWED, "403"),
                        row(LIST_ENTRIES, "401", "403", "403", ALLOWED, "403"),
                        row(LIST_REFRESH, "401", "403", "403", ALLOWED, "403"),
                        row(AUDIT_VERIFY, "401", "403", "403", ALLOWED, "403"),
                        row(AUDIT_ENTRIES, "401", "403", "403", ALLOWED, "403"),
                        row(AUDIT_TYPES, "401", "403", "403", ALLOWED, "403"),
                        row(REPLAY, "401", "403", "403", ALLOWED, "403"),
                        row(LABELS, "401", "403", "403", ALLOWED, "403"),
                        row(SYSTEM_HEALTH, "401", "403", "403", ALLOWED, "403"),
                        row(UNKNOWN, "401", "403", "403", "403", "403"))
                .flatMap(r -> r);
    }

    private static Stream<Arguments> row(Call call, String... expected) {
        Caller[] callers = Caller.values();
        return Stream.of(callers).map(c -> Arguments.of(call, c, expected[c.ordinal()]));
    }

    @ParameterizedTest(name = "{0} as {1} -> {2}")
    @MethodSource("table")
    void endpointFollowsTheRoleTable(Call call, Caller caller, String expected) throws Exception {
        HttpResponse<String> response = send(call, caller.token);

        if (expected.equals(ALLOWED)) {
            assertThat(response.statusCode()).isNotIn(401, 403);
        } else {
            assertThat(response.statusCode()).isEqualTo(Integer.parseInt(expected));
            assertThat(response.headers().firstValue("Content-Type"))
                    .hasValueSatisfying(t -> assertThat(t).startsWith("application/problem+json"));
            assertThat(response.body()).contains("https://rased.example/problems/");
        }
    }

    @Test
    void expiredToken_isRefused() throws Exception {
        assertThat(send(PAY, TestJwts.expired()).statusCode()).isEqualTo(401);
    }

    @Test
    void tokenForAnotherApi_isRefused() throws Exception {
        assertThat(send(PAY, TestJwts.forOtherAudience()).statusCode()).isEqualTo(401);
    }

    @Test
    void garbageToken_isRefused_withoutDetails() throws Exception {
        HttpResponse<String> response = send(PAY, "not-a-token");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("WWW-Authenticate"))
                .hasValueSatisfying(h -> assertThat(h).startsWith("Bearer"));
        assertThat(response.body()).doesNotContainIgnoringCase("exception").doesNotContain("not-a-token");
    }

    @Test
    void health_isOpen() throws Exception {
        assertThat(send(new Call("GET", "/actuator/health"), null).statusCode()).isNotIn(401, 403);
    }

    private HttpResponse<String> send(Call call, String token) throws IOException, InterruptedException {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + call.path()))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", "sec-" + UUID.randomUUID());
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        builder.method(
                call.method(),
                call.method().equals("GET")
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString("{}"));
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
