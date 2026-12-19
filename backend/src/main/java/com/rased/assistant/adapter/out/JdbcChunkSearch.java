package com.rased.assistant.adapter.out;

import com.rased.assistant.domain.AccessScope;
import com.rased.assistant.domain.Source;
import com.rased.assistant.port.ChunkSearch;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The searches on {@code rag_chunk} (V15). The access filter is in the {@code WHERE} clause of the
 * same query that ranks, never applied afterwards.
 */
public class JdbcChunkSearch implements ChunkSearch {

    private static final String COLUMNS = "c.id, d.source_path, c.section, c.heading, c.content, d.version_checksum";

    private final JdbcClient jdbc;

    public JdbcChunkSearch(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Source> byKeyword(String query, Set<AccessScope> scopes, int limit) {
        if (scopes.isEmpty() || query.isBlank()) {
            return List.of();
        }
        // plainto_tsquery stems the words and joins them with AND ("&"); a question rarely has all
        // its words in one section, so the ANDs become ORs and ts_rank_cd ranks by how many match.
        return jdbc.sql("with q as (select replace(plainto_tsquery('english', :query)::text, '&', '|') as text)"
                        + " select " + COLUMNS + ", ts_rank_cd(c.content_tsv, q.text::tsquery) as score"
                        + " from rag_chunk c join rag_document d on d.id = c.document_id, q"
                        + " where q.text <> '' and d.access_scope = any (:scopes)"
                        + " and c.content_tsv @@ q.text::tsquery"
                        + " order by score desc, c.id limit :limit")
                .param("query", query)
                .param("scopes", names(scopes))
                .param("limit", limit)
                .query(JdbcChunkSearch::toSource)
                .list();
    }

    @Override
    public List<Source> byVector(float[] query, String embeddingModel, Set<AccessScope> scopes, int limit) {
        if (scopes.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("select " + COLUMNS + ", 1 - (c.embedding <=> cast(:vector as vector)) as score"
                        + " from rag_chunk c join rag_document d on d.id = c.document_id"
                        + " where d.access_scope = any (:scopes) and d.embedding_model = :model"
                        + " order by c.embedding <=> cast(:vector as vector), c.id limit :limit")
                .param("vector", JdbcCorpusStore.toVector(query))
                .param("scopes", names(scopes))
                .param("model", embeddingModel)
                .param("limit", limit)
                .query(JdbcChunkSearch::toSource)
                .list();
    }

    private static String[] names(Set<AccessScope> scopes) {
        return scopes.stream().map(Enum::name).toArray(String[]::new);
    }

    private static Source toSource(ResultSet rs, int n) throws SQLException {
        return new Source(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getDouble(7));
    }
}
