package com.rased.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.PostgresTestcontainer;
import com.rased.TestJwts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * AC-US-22.3 / TC-24 through the API: beyond the per-user limit the answer is 429 with
 * Retry-After, before the case is even looked up, so a flood of questions costs nothing.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
@TestPropertySource(properties = "rased.assistant.limits.per-minute=2")
class AssistantLimitsIT {

    @LocalServerPort
    int port;

    @Test
    void theThirdQuestionInAMinuteIs429() throws Exception {
        String token = TestJwts.user("limited-" + UUID.randomUUID(), "analyst");
        String path = "/api/v1/cases/" + UUID.randomUUID() + "/assistant/explain";

        assertThat(post(path, token).statusCode()).isEqualTo(404);
        assertThat(post(path, token).statusCode()).isEqualTo(404);
        HttpResponse<String> third = post(path, token);

        assertThat(third.statusCode()).isEqualTo(429);
        assertThat(third.body()).contains("problems/rate-limited");
        assertThat(third.headers().firstValue("Retry-After"))
                .hasValueSatisfying(v -> assertThat(Integer.parseInt(v)).isBetween(1, 30));
        // another user is not affected
        assertThat(post(path, TestJwts.user("other-" + UUID.randomUUID(), "analyst"))
                        .statusCode())
                .isEqualTo(404);
    }

    private HttpResponse<String> post(String path, String token) throws Exception {
        return HttpClient.newHttpClient()
                .send(
                        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                                .header("Authorization", "Bearer " + token)
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
    }
}
