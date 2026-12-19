package com.rased.assistant.adapter.out;

import com.rased.assistant.domain.ModelUnavailableException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Small JSON-over-HTTP client shared by the model adapters. Every failure (network, timeout, an
 * HTTP error, unreadable JSON) becomes a {@link ModelUnavailableException} naming the provider,
 * never the request body, which may hold payment data.
 */
final class JsonHttp {

    private final String provider;
    private final Duration timeout;
    private final JsonMapper json;
    private final HttpClient client;

    JsonHttp(String provider, Duration timeout, JsonMapper json) {
        this.provider = provider;
        this.timeout = timeout;
        this.json = json;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    JsonNode post(URI uri, Object body, Map<String, String> headers) {
        var request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        headers.forEach(request::header);
        return send(request.build());
    }

    JsonNode get(URI uri) {
        return send(HttpRequest.newBuilder(uri).timeout(timeout).GET().build());
    }

    private JsonNode send(HttpRequest request) {
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ModelUnavailableException(
                    provider + " unreachable or too slow: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelUnavailableException("interrupted while waiting for " + provider, e);
        }
        if (response.statusCode() == 429) {
            throw new ModelUnavailableException(provider + " quota or rate limit reached (HTTP 429)");
        }
        if (response.statusCode() != 200) {
            throw new ModelUnavailableException(provider + " answered HTTP " + response.statusCode());
        }
        try {
            return json.readTree(response.body());
        } catch (JacksonException e) {
            throw new ModelUnavailableException(provider + " sent an answer that is not JSON", e);
        }
    }

    ModelUnavailableException unexpected(String what) {
        return new ModelUnavailableException(provider + " answer has no " + what);
    }
}
