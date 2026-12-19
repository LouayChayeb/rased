package com.rased.assistant.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * A retrieved piece of the corpus, as given to the model and cited in the answer.
 *
 * @param chunkId stored with the interaction (which sources an answer used)
 * @param path e.g. {@code corpus/screening-policy.md}
 * @param section e.g. {@code 4.2}
 * @param version the document's SHA-256, so a citation names the exact text
 * @param score final rank score, higher is better (for tests and logs, not shown)
 */
public record Source(
        UUID chunkId, String path, String section, String heading, String content, String version, double score) {

    public Source {
        Objects.requireNonNull(chunkId, "chunkId");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(section, "section");
        Objects.requireNonNull(content, "content");
    }

    /** {@code corpus/screening-policy.md#4.2} */
    public String ref() {
        return path + "#" + section;
    }

    public Source withScore(double newScore) {
        return new Source(chunkId, path, section, heading, content, version, newScore);
    }
}
