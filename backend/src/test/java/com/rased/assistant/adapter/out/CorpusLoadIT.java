package com.rased.assistant.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.PostgresTestcontainer;
import com.rased.assistant.BagOfWordsEmbedder;
import com.rased.assistant.application.CorpusIngestor;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/** T-5.2 against PostgreSQL + pgvector: the real corpus/ is loaded, searchable by words and by vector. */
@SpringBootTest
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, BagOfWordsEmbedder.class})
class CorpusLoadIT {

    @Autowired
    CorpusIngestor ingestor;

    @Autowired
    JdbcClient jdbc;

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
                .param(JdbcCorpusStore.toVector(BagOfWordsEmbedder.EMBEDDER.embed(
                        "Wire transfers\nCross-border wire transfers must carry accurate originator" + " information")))
                .query(String.class)
                .single();
        assertThat(nearest).isEqualTo("R.16");
    }
}
