package com.rased.assistant.adapter.out;

import com.rased.assistant.domain.Completion;
import com.rased.assistant.domain.Prompt;
import com.rased.assistant.port.Assistant;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Chat model through the Gemini API free tier (ADR-0004, the cloud adapter). Billing is never
 * enabled on the key, so going over the free quota gives HTTP 429, never a bill. Data leaves the
 * machine: Rased only holds fake payments, and only the fields the prompt needs are sent.
 *
 * <p>The key travels in the {@code x-goog-api-key} header, not in the URL, so it never shows up in
 * access logs.
 */
public class GeminiAssistant implements Assistant {

    private final URI generateUri;
    private final String model;
    private final String apiKey;
    private final JsonHttp http;

    public GeminiAssistant(URI baseUri, String model, String apiKey, Duration timeout, JsonMapper json) {
        this.generateUri = baseUri.resolve("/v1beta/models/" + model + ":generateContent");
        this.model = model;
        this.apiKey = apiKey;
        this.http = new JsonHttp("Gemini", timeout, json);
    }

    @Override
    public Completion complete(Prompt prompt) {
        var body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", prompt.system()))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt.user())))),
                "generationConfig", Map.of("temperature", 0, "maxOutputTokens", prompt.maxOutputTokens()));
        JsonNode root = http.post(generateUri, body, Map.of("x-goog-api-key", apiKey));
        JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
        var text = new StringBuilder();
        for (JsonNode part : parts) {
            text.append(part.path("text").asString(""));
        }
        if (text.isEmpty()) {
            // No text: blocked by a safety filter, or cut off before the first word.
            throw http.unexpected("text (finishReason "
                    + root.path("candidates").path(0).path("finishReason").asString("none") + ")");
        }
        JsonNode usage = root.path("usageMetadata");
        return new Completion(
                text.toString(),
                "gemini:" + root.path("modelVersion").asString(model),
                usage.path("promptTokenCount").asInt(0),
                usage.path("candidatesTokenCount").asInt(0));
    }
}
