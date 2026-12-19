package com.rased.assistant.domain;

import java.util.Objects;

/**
 * One searchable piece of a corpus document.
 *
 * @param position order in the document, from 0
 * @param section the section ID cited as {@code <path>#<section>}, e.g. {@code 4.2}
 * @param heading the section heading without its ID, e.g. {@code Name match hold}
 * @param content the section text (or one part of a long section)
 */
public record CorpusChunk(int position, String section, String heading, String content) {

    public CorpusChunk {
        Objects.requireNonNull(section, "section");
        Objects.requireNonNull(heading, "heading");
        Objects.requireNonNull(content, "content");
    }

    /** What is embedded: the heading gives the vector the section's topic. */
    public String textForEmbedding() {
        return heading.isEmpty() ? content : heading + "\n" + content;
    }
}
