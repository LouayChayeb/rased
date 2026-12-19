package com.rased.assistant.adapter.out;

import com.rased.assistant.domain.Completion;
import com.rased.assistant.domain.ModelUnavailableException;
import com.rased.assistant.domain.Prompt;
import com.rased.assistant.port.Assistant;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Chat model running in Ollama on the same machine (ADR-0004, the main adapter): offline and free.
 * Calls {@code POST /api/chat} without streaming, temperature 0 so the same question gives the
 * same answer.
 *
 * <p>The model version is {@code ollama:<name>@<first 12 characters of the digest>}, read once
 * from {@code GET /api/tags}. When a digest is pinned in the configuration and the installed model
 * has another one (someone pulled a newer build under the same name), every call is refused: a
 * changed model must go through the RAG evaluation first.
 */
public class OllamaAssistant implements Assistant {

    /** Fixed sampling seed: with temperature 0 it makes the same prompt give the same answer. */
    static final int SEED = 42;

    private final URI chatUri;
    private final URI tagsUri;
    private final String model;
    private final String pinnedDigest;
    private final JsonHttp http;
    private volatile String modelVersion;

    /**
     * @param pinnedDigest the expected digest (or its first characters); blank = not pinned
     */
    public OllamaAssistant(URI baseUri, String model, String pinnedDigest, Duration timeout, JsonMapper json) {
        this.chatUri = baseUri.resolve("/api/chat");
        this.tagsUri = baseUri.resolve("/api/tags");
        this.model = model;
        this.pinnedDigest = pinnedDigest == null ? "" : pinnedDigest.strip();
        this.http = new JsonHttp("Ollama", timeout, json);
    }

    @Override
    public Completion complete(Prompt prompt) {
        String version = modelVersion();
        var body = Map.of(
                "model",
                model,
                "stream",
                false,
                "messages",
                List.of(
                        Map.of("role", "system", "content", prompt.system()),
                        Map.of("role", "user", "content", prompt.user())),
                "options",
                Map.of("temperature", 0, "seed", SEED, "num_predict", prompt.maxOutputTokens()));
        JsonNode root = http.post(chatUri, body, Map.of());
        JsonNode content = root.path("message").path("content");
        if (!content.isString()) {
            throw http.unexpected("message.content");
        }
        return new Completion(
                content.asString(),
                version,
                root.path("prompt_eval_count").asInt(0),
                root.path("eval_count").asInt(0));
    }

    /** Looked up on first use, so the backend starts even when Ollama isn't running yet. */
    String modelVersion() {
        String v = modelVersion;
        if (v == null) {
            v = OllamaModels.version(http, tagsUri, model, pinnedDigest);
            modelVersion = v;
        }
        return v;
    }

    /** Reads digests from {@code /api/tags}; shared with {@link OllamaEmbedder}. */
    static final class OllamaModels {

        private OllamaModels() {}

        static String version(JsonHttp http, URI tagsUri, String model, String pinnedDigest) {
            JsonNode tags = http.get(tagsUri);
            for (JsonNode m : tags.path("models")) {
                String name = m.path("name").asString("");
                if (name.equals(model) || name.equals(model + ":latest")) {
                    String digest = m.path("digest").asString("");
                    if (!pinnedDigest.isEmpty() && !digest.startsWith(pinnedDigest)) {
                        throw new ModelUnavailableException("Ollama model " + model + " has digest "
                                + shortDigest(digest) + ", but " + pinnedDigest + " is pinned");
                    }
                    return "ollama:" + model + "@" + shortDigest(digest);
                }
            }
            throw new ModelUnavailableException("Ollama has no model " + model + " (run: ollama pull " + model + ")");
        }

        private static String shortDigest(String digest) {
            String hex = digest.startsWith("sha256:") ? digest.substring(7) : digest;
            return hex.length() > 12 ? hex.substring(0, 12) : hex;
        }
    }
}
