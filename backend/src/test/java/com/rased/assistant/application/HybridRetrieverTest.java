package com.rased.assistant.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.assistant.domain.AccessScope;
import com.rased.assistant.domain.ModelUnavailableException;
import com.rased.assistant.domain.Source;
import com.rased.assistant.domain.Viewer;
import com.rased.assistant.port.ChunkSearch;
import com.rased.assistant.port.Embedder;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HybridRetrieverTest {

    private final List<Set<AccessScope>> scopesAsked = new ArrayList<>();
    private final Source keywordHit = new Source(UUID.randomUUID(), "corpus/p.md", "1", "h", "k", "v", 0);

    private final ChunkSearch search = new ChunkSearch() {
        @Override
        public List<Source> byKeyword(String query, Set<AccessScope> scopes, int limit) {
            scopesAsked.add(scopes);
            return List.of(keywordHit);
        }

        @Override
        public List<Source> byVector(float[] query, String model, Set<AccessScope> scopes, int limit) {
            scopesAsked.add(scopes);
            return List.of();
        }
    };

    private static Embedder embedder(boolean down) {
        return new Embedder() {
            @Override
            public float[] embed(String text) {
                if (down) {
                    throw new ModelUnavailableException("Ollama unreachable");
                }
                return new float[] {1};
            }

            @Override
            public String modelVersion() {
                return "m";
            }

            @Override
            public int dimensions() {
                return 1;
            }
        };
    }

    @Test
    void bothSearchesGetTheViewersScopes() {
        var result = new HybridRetriever(search, embedder(false)).retrieve("q", new Viewer("a", Set.of("analyst")), 5);

        assertThat(result.vectorUsed()).isTrue();
        assertThat(scopesAsked).hasSize(2).allMatch(s -> s.equals(Set.of(AccessScope.ALL)));
    }

    @Test
    void keywordSearchStillAnswersWhenTheEmbeddingModelIsDown() {
        var result = new HybridRetriever(search, embedder(true)).retrieve("q", new Viewer("a", Set.of("analyst")), 5);

        assertThat(result.vectorUsed()).isFalse();
        assertThat(result.sources()).containsExactly(keywordHit.withScore(1.0 / 61));
    }

    @Test
    void noScopeMeansNoSearchAtAll() {
        var result = new HybridRetriever(search, embedder(false)).retrieve("q", new Viewer("c", Set.of()), 5);

        assertThat(result.sources()).isEmpty();
        assertThat(scopesAsked).isEmpty();
    }
}
