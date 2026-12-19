package com.rased.assistant.port;

import com.rased.assistant.domain.CorpusDocument;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The loaded documents and their chunks with embeddings (PostgreSQL + pgvector). */
public interface CorpusStore {

    /** What is loaded for a path now. */
    record Loaded(String checksum, String embeddingModel) {}

    Optional<Loaded> loaded(String path);

    /** Replaces the document and all its chunks in one transaction; {@code vectors} by chunk. */
    void replace(CorpusDocument document, List<float[]> vectors, String embeddingModel);

    /** Removes documents that are no longer in the manifest; returns how many. */
    int removeAllExcept(Set<String> paths);
}
