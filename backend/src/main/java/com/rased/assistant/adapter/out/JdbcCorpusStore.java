package com.rased.assistant.adapter.out;

import com.rased.assistant.domain.CorpusChunk;
import com.rased.assistant.domain.CorpusDocument;
import com.rased.assistant.port.CorpusStore;
import com.rased.shared.Ids;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** Tables from V15__assistant_corpus.sql. Vectors are sent as pgvector text, {@code [0.1,0.2]}. */
public class JdbcCorpusStore implements CorpusStore {

    private final JdbcClient jdbc;
    private final JdbcTemplate template;
    private final Clock clock;

    public JdbcCorpusStore(JdbcClient jdbc, JdbcTemplate template, Clock clock) {
        this.jdbc = jdbc;
        this.template = template;
        this.clock = clock;
    }

    @Override
    public Optional<Loaded> loaded(String path) {
        return jdbc.sql("select version_checksum, embedding_model from rag_document where source_path = ?")
                .param(path)
                .query((rs, n) -> new Loaded(rs.getString(1), rs.getString(2)))
                .optional();
    }

    @Override
    @Transactional
    public void replace(CorpusDocument doc, List<float[]> vectors, String embeddingModel) {
        if (vectors.size() != doc.chunks().size()) {
            throw new IllegalArgumentException("one vector per chunk");
        }
        jdbc.sql("delete from rag_document where source_path = ?")
                .param(doc.path())
                .update();
        UUID id = Ids.newId();
        jdbc.sql("insert into rag_document (id, source_path, title, version_checksum, access_scope,"
                        + " embedding_model, ingested_at) values (?, ?, ?, ?, ?, ?, ?)")
                .params(
                        id,
                        doc.path(),
                        doc.title(),
                        doc.checksum(),
                        doc.access().name(),
                        embeddingModel,
                        Timestamp.from(clock.instant()))
                .update();
        var rows = new ArrayList<Object[]>();
        for (int i = 0; i < doc.chunks().size(); i++) {
            CorpusChunk c = doc.chunks().get(i);
            rows.add(new Object[] {
                Ids.newId(), id, c.position(), c.section(), c.heading(), c.content(), toVector(vectors.get(i))
            });
        }
        template.batchUpdate(
                "insert into rag_chunk (id, document_id, position, section, heading, content, embedding)"
                        + " values (?, ?, ?, ?, ?, ?, ?::vector)",
                rows);
    }

    @Override
    @Transactional
    public int removeAllExcept(Set<String> paths) {
        return jdbc.sql("delete from rag_document where not (source_path = any (?))")
                .param(paths.toArray(String[]::new))
                .update();
    }

    /** pgvector's text form. */
    static String toVector(float[] v) {
        var sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
