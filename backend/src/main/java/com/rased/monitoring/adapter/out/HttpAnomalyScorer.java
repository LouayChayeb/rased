package com.rased.monitoring.adapter.out;

import com.rased.monitoring.domain.AnomalyScore;
import com.rased.monitoring.port.AnomalyScorer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls {@code POST /score} of the anomaly service (ml/, ADR-0011) with a short timeout. Any
 * error, timeout or unexpected answer is thrown, so the payment is held (fail closed).
 */
public class HttpAnomalyScorer implements AnomalyScorer {

    private static final Duration WARM_UP_TIMEOUT = Duration.ofSeconds(5);

    private final URI scoreUri;
    private final Duration timeout;
    private final HttpClient client;
    private final JsonMapper json;

    public HttpAnomalyScorer(URI baseUri, Duration timeout, JsonMapper json) {
        this.scoreUri = baseUri.resolve("/score");
        this.timeout = timeout;
        this.json = json;
        this.client = HttpClient.newBuilder()
                .connectTimeout(timeout.multipliedBy(4))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    @Override
    public AnomalyScore score(Map<String, Double> features) {
        String body = json.writeValueAsString(Map.of("features", features));
        var request = HttpRequest.newBuilder(scoreUri)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new AnomalyServiceException(
                    "anomaly service unreachable: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AnomalyServiceException("interrupted while scoring", e);
        }
        if (response.statusCode() != 200) {
            throw new AnomalyServiceException("anomaly service answered HTTP " + response.statusCode(), null);
        }
        JsonNode root = json.readTree(response.body());
        var reasons = new ArrayList<AnomalyScore.Reason>();
        for (JsonNode r : root.required("topReasons")) {
            reasons.add(new AnomalyScore.Reason(
                    r.required("feature").asString(), r.required("contribution").decimalValue()));
        }
        return new AnomalyScore(
                new BigDecimal(root.required("score").asString()),
                reasons,
                root.required("modelVersion").asString());
    }

    /**
     * One call with a generous timeout: opens the connection and wakes both sides up. The answer
     * is ignored; if the service is down, real calls fail and hold the payment as before.
     */
    @Override
    public void warmUp() {
        var request = HttpRequest.newBuilder(scoreUri)
                .timeout(WARM_UP_TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"features\":{}}"))
                .build();
        try {
            client.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (IOException e) {
            // down or slow: nothing to warm
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The anomaly service could not give an answer. */
    public static class AnomalyServiceException extends RuntimeException {
        AnomalyServiceException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
