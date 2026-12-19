package com.rased.assistant.adapter.out;

import com.rased.assistant.port.Embedder;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Embedding model in Ollama, {@code POST /api/embed} (default {@code nomic-embed-text}, 768 numbers). */
public class OllamaEmbedder implements Embedder {

    private final URI embedUri;
    private final URI tagsUri;
    private final String model;
    private final int dimensions;
    private final JsonHttp http;
    private volatile String modelVersion;

    public OllamaEmbedder(URI baseUri, String model, int dimensions, Duration timeout, JsonMapper json) {
        this.embedUri = baseUri.resolve("/api/embed");
        this.tagsUri = baseUri.resolve("/api/tags");
        this.model = model;
        this.dimensions = dimensions;
        this.http = new JsonHttp("Ollama", timeout, json);
    }

    @Override
    public float[] embed(String text) {
        JsonNode root = http.post(embedUri, Map.of("model", model, "input", text), Map.of());
        return Vectors.read(root.path("embeddings").path(0), dimensions, http);
    }

    @Override
    public String modelVersion() {
        String v = modelVersion;
        if (v == null) {
            v = OllamaAssistant.OllamaModels.version(http, tagsUri, model, "");
            modelVersion = v;
        }
        return v;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }
}
