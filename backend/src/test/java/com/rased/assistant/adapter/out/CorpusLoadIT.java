package com.rased.assistant.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.PostgresTestcontainer;
import com.rased.assistant.application.CorpusIngestor;
import com.rased.assistant.port.Embedder;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/** T-5.2 against PostgreSQL + pgvector: the real corpus/ is loaded, searchable by words and by vector. */
@SpringBootTest
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, CorpusLoadIT.FakeEmbedder.class})
class CorpusLoadIT {

    @Autowired
    CorpusIngestor ingestor;

    @Autowired
    JdbcClient jdbc;

    /** No model in tests: a bag-of-words vector, so texts sharing words are close. */
    @TestConfiguration(proxyBeanMethods = false)
    static class FakeEmbedder {
        @Bean
        @Primary
        Embedder fakeEmbedder() {
            return new Embedder() {
                @Override
                public float[] embed(String text) {
                    float[] v = new float[768];
                    for (String word : text.toLowerCase(Locale.ROOT).split("\\W+")) {
                        v[Math.floorMod(word.hashCode(), 768)] += 1;
                    }
                    v[0] += 0.001f; // never all zeros (cosine distance needs a length)
                    return v;
                }

                @Override
                public String modelVersion() {
                    return "test:bag-of-words";
                }

                @Override
                public int dimensions() {
                    return 768;
                }
            };
        }
    }

    @Test
    void loadsTheReviewedCorpusOnceAndKeepsItsVersionAndAccess() {
        var first = ingestor.ingest();
        var second = ingestor.ingest();

        assertThat(first.refused()).isEmpty();
        assertThat(second.loaded()).isEmpty();
        assertThat(second.unchanged())
                .contains(
                        "corpus/screening-policy.md",
                        "corpus/fatf-recommendations.md",
                        "corpus/rule-descriptions.md",
                        "corpus/supervisor-guidance.md");
        assertThat(jdbc.sql("select access_scope from rag_document where source_path = ?")
                        .param("corpus/supervisor-guidance.md")
                        .query(String.class)
                        .single())
                .isEqualTo("SUPERVISOR");
        assertThat(jdbc.sql("select version_checksum from rag_document where source_path = ?")
                        .param("corpus/screening-policy.md")
                        .query(String.class)
                        .single())
                .hasSize(64);
    }

    @Test
    void chunksAreFoundByKeywordAndByVector() {
        ingestor.ingest();

        List<String> byWord = jdbc.sql("select c.section from rag_chunk c join rag_document d on d.id = c.document_id"
                        + " where d.source_path = 'corpus/rule-descriptions.md'"
                        + " and c.content_tsv @@ plainto_tsquery('english', 'smurfing')")
                .query(String.class)
                .list();
        assertThat(byWord).containsExactly("STRUCTURING");

        String nearest = jdbc.sql("select c.section from rag_chunk c order by c.embedding <=> ?::vector limit 1")
                .param(JdbcCorpusStore.toVector(new FakeEmbedder()
                        .fakeEmbedder()
                        .embed("Wire transfers\nCross-border wire transfers must carry accurate originator"
                                + " information")))
                .query(String.class)
                .single();
        assertThat(nearest).isEqualTo("R.16");
    }
}
