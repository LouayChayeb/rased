package com.rased.assistant.adapter.out;

import com.rased.assistant.domain.Interaction;
import com.rased.assistant.domain.Source;
import com.rased.assistant.port.InteractionLog;
import java.sql.Timestamp;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;

/** {@code assistant_interaction} in PostgreSQL (V17). */
public class JdbcInteractionLog implements InteractionLog {

    private final JdbcClient jdbc;

    public JdbcInteractionLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(Interaction i) {
        jdbc.sql("insert into assistant_interaction (id, case_id, user_id, task, question, prompt_system,"
                        + " prompt_user, prompt_hash, source_chunk_ids, source_refs, model_version, answer,"
                        + " dont_know, injection_flagged, tokens_used, at)"
                        + " values (?, ?, ?, ?, ?, ?, ?, ?, cast(? as uuid[]), cast(? as text[]), ?, ?, ?, ?, ?, ?)")
                .params(
                        i.id(),
                        i.caseId(),
                        i.userId(),
                        i.task().name(),
                        i.question(),
                        i.prompt().system(),
                        i.prompt().user(),
                        i.promptHash(),
                        arrayLiteral(i.sources().stream()
                                .map(s -> s.chunkId().toString())
                                .toList()),
                        arrayLiteral(i.sources().stream().map(Source::ref).toList()),
                        i.modelVersion(),
                        i.answer(),
                        i.dontKnow(),
                        i.injectionFlagged(),
                        i.tokensUsed(),
                        Timestamp.from(i.at()))
                .update();
    }

    /** A PostgreSQL array literal with every element quoted: {@code {"a","b"}}. */
    static String arrayLiteral(List<String> values) {
        return values.stream()
                .map(v -> "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
                .collect(Collectors.joining(",", "{", "}"));
    }
}
