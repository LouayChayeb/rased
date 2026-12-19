package com.rased.assistant.application;

import com.rased.assistant.domain.AccessScope;
import com.rased.assistant.domain.HybridRanking;
import com.rased.assistant.domain.ModelUnavailableException;
import com.rased.assistant.domain.Source;
import com.rased.assistant.domain.Viewer;
import com.rased.assistant.port.ChunkSearch;
import com.rased.assistant.port.Embedder;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds the corpus sections for a question (T-5.3, ADR-0010): permission filter, keyword search
 * and vector search, merge, re-rank.
 *
 * <p>If the embedding model is down, the keyword half still answers and {@link Result#vectorUsed()}
 * is false; the assistant can still cite exact rule names and sections.
 */
public class HybridRetriever {

    private static final Logger LOG = LoggerFactory.getLogger(HybridRetriever.class);

    /** Candidates from each half before merging. */
    static final int CANDIDATES = 20;

    public record Result(List<Source> sources, boolean vectorUsed) {}

    private final ChunkSearch search;
    private final Embedder embedder;

    public HybridRetriever(ChunkSearch search, Embedder embedder) {
        this.search = search;
        this.embedder = embedder;
    }

    public Result retrieve(String question, Viewer viewer, int limit) {
        Set<AccessScope> scopes = viewer.scopes();
        if (scopes.isEmpty() || question.isBlank()) {
            return new Result(List.of(), false);
        }
        List<Source> byKeyword = search.byKeyword(question, scopes, CANDIDATES);
        List<Source> byVector = List.of();
        boolean vectorUsed = false;
        try {
            byVector = search.byVector(embedder.embed(question), embedder.modelVersion(), scopes, CANDIDATES);
            vectorUsed = true;
        } catch (ModelUnavailableException e) {
            LOG.warn("Vector search skipped, the embedding model is unavailable: {}", e.getMessage());
        }
        return new Result(HybridRanking.rank(question, byKeyword, byVector, limit), vectorUsed);
    }
}
