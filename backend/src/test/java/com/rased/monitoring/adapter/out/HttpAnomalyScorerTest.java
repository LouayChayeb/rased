package com.rased.monitoring.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.monitoring.domain.AnomalyScore;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The HTTP client against a stub of the Python service's {@code /score}. */
class HttpAnomalyScorerTest {

    private final AtomicReference<String> received = new AtomicReference<>();
    private HttpServer server;

    private HttpAnomalyScorer stub(int status, String body, long delayMillis) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/score", exchange -> {
            received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        return new HttpAnomalyScorer(
                base, Duration.ofMillis(300), JsonMapper.builder().build());
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void readsScoreReasonsAndVersion() throws IOException {
        HttpAnomalyScorer scorer = stub(200, """
                {"score":0.9745,"topReasons":[{"feature":"amountVsUsual","contribution":0.6181}],
                 "modelVersion":"anomaly-iforest-1.0.0+seed42"}""", 0);

        AnomalyScore score = scorer.score(Map.of("isNight", 1.0));

        assertThat(score.score()).isEqualByComparingTo("0.9745");
        assertThat(score.topReasons()).extracting(AnomalyScore.Reason::feature).containsExactly("amountVsUsual");
        assertThat(score.modelVersion()).isEqualTo("anomaly-iforest-1.0.0+seed42");
        assertThat(received.get()).isEqualTo("{\"features\":{\"isNight\":1.0}}");
    }

    @Test
    void anErrorAnswer_isThrown() throws IOException {
        HttpAnomalyScorer scorer = stub(422, "{\"detail\":\"bad\"}", 0);

        assertThatThrownBy(() -> scorer.score(Map.of()))
                .isInstanceOf(HttpAnomalyScorer.AnomalyServiceException.class)
                .hasMessageContaining("422");
    }

    @Test
    void aSlowAnswer_isThrown() throws IOException {
        HttpAnomalyScorer scorer = stub(200, "{}", 1_000);

        assertThatThrownBy(() -> scorer.score(Map.of()))
                .isInstanceOf(HttpAnomalyScorer.AnomalyServiceException.class)
                .hasMessageContaining("unreachable");
    }
}
