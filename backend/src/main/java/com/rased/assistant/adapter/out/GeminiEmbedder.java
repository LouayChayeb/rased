package com.rased.assistant.adapter.out;

import com.rased.assistant.port.Embedder;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Embeddings through the Gemini API ({@code embedContent}), cut to the configured length. */
public class GeminiEmbedder implements Embedder {

    private final URI embedUri;
    private final String model;
    private final String apiKey;
    private final int dimensions;
    private final JsonHttp http;

    public GeminiEmbedder(URI baseUri, String model, String apiKey, int dimensions, Duration timeout, JsonMapper json) {
        this.embedUri = baseUri.resolve("/v1beta/models/" + model + ":embedContent");
        this.model = model;
        this.apiKey = apiKey;
        this.dimensions = dimensions;
        this.http = new JsonHttp("Gemini", timeout, json);
    }

    @Override
    public float[] embed(String text) {
        var body = Map.of(
                "model",
                "models/" + model,
                "content",
                Map.of("parts", List.of(Map.of("text", text))),
                "outputDimensionality",
                dimensions);
        JsonNode root = http.post(embedUri, body, Map.of("x-goog-api-key", apiKey));
        return Vectors.read(root.path("embedding").path("values"), dimensions, http);
    }

    @Override
    public String modelVersion() {
        return "gemini:" + model + "/" + dimensions;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }
}
