package com.rased.assistant.port;

import com.rased.assistant.domain.ModelUnavailableException;

/**
 * Turns text into a vector for the pgvector search (ADR-0010). Vectors from different models can't
 * be compared, so every stored vector keeps the {@link #modelVersion()} that made it.
 */
public interface Embedder {

    /**
     * @return a vector of {@link #dimensions()} numbers
     * @throws ModelUnavailableException if the model cannot answer
     */
    float[] embed(String text);

    /** e.g. {@code ollama:nomic-embed-text} */
    String modelVersion();

    /** Length of every vector; the database column has the same size. */
    int dimensions();
}
