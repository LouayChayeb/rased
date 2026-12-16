package com.rased.audit;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.PostgresTestcontainer;
import com.rased.TestJwts;
import com.rased.audit.domain.NewAuditEntry;
import com.rased.audit.port.AuditStore;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code GET /api/v1/audit/entries} against real PostgreSQL: newest first, filtered, paged by
 * sequence number, and each entry checked against its content and its neighbour. Other tests write
 * to the same chain, so this one filters by an actor of its own.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class AuditEntriesIT {

    @LocalServerPort
    int port;

    @Autowired
    AuditStore store;

    @Autowired
    JsonMapper json;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void listsOwnEntries_newestFirst_checked_andPaged() throws Exception {
        String actor = "auditor-" + UUID.randomUUID().toString().substring(0, 8);
        for (int i = 1; i <= 3; i++) {
            store.append(new NewAuditEntry(
                    "TEST_EVENT", actor, Instant.now(), "OFAC_SDN#1", "thresholds-v2", "none", "{\"n\":" + i + "}"));
        }

        JsonNode first = get("/api/v1/audit/entries?size=2&actor=" + actor);

        assertThat(first.get("total").asLong()).isEqualTo(3);
        List<Integer> ns = first.get("items")
                .valueStream()
                .map(e -> e.get("payload").get("n").asInt())
                .toList();
        assertThat(ns).containsExactly(3, 2);
        for (JsonNode e : first.get("items")) {
            assertThat(e.get("hashMatches").asBoolean()).isTrue();
            assertThat(e.get("linked").asBoolean()).isTrue();
            assertThat(e.get("hash").asString()).hasSize(64);
        }

        long before = first.get("nextBefore").asLong();
        JsonNode second = get("/api/v1/audit/entries?size=2&actor=" + actor + "&before=" + before);
        assertThat(second.get("items").size()).isEqualTo(1);
        assertThat(second.get("items").get(0).get("payload").get("n").asInt()).isEqualTo(1);
        assertThat(second.get("nextBefore").isNull()).isTrue();
    }

    @Test
    void listsEventTypes() throws Exception {
        store.append(new NewAuditEntry("TEST_EVENT", "auditor", Instant.now(), "-", "-", "-", "{}"));
        JsonNode types = get("/api/v1/audit/event-types");
        assertThat(types.valueStream().map(JsonNode::asString)).contains("TEST_EVENT");
    }

    @Test
    void badSize_is400() throws Exception {
        assertThat(send("/api/v1/audit/entries?size=0").statusCode()).isEqualTo(400);
        assertThat(send("/api/v1/audit/entries?before=x").statusCode()).isEqualTo(400);
    }

    private JsonNode get(String path) throws Exception {
        var response = send(path);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private HttpResponse<String> send(String path) throws Exception {
        return http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Authorization", "Bearer " + TestJwts.user("admin1", "admin"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
