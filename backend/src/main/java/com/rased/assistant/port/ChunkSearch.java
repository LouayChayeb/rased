package com.rased.assistant.port;

import com.rased.assistant.domain.AccessScope;
import com.rased.assistant.domain.Source;
import java.util.List;
import java.util.Set;

/**
 * The two halves of the hybrid search. Both only look at documents whose access scope is in
 * {@code scopes}: chunks a user may not see are never candidates, so no ranking step can leak them
 * (FR-AST-05).
 */
public interface ChunkSearch {

    /** Full-text search, best first; any word of the query may match. */
    List<Source> byKeyword(String query, Set<AccessScope> scopes, int limit);

    /** Nearest by cosine distance, best first, among chunks embedded with {@code embeddingModel}. */
    List<Source> byVector(float[] query, String embeddingModel, Set<AccessScope> scopes, int limit);
}
