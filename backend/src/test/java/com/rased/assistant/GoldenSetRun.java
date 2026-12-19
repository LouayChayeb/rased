package com.rased.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.PostgresTestcontainer;
import com.rased.assistant.application.CorpusIngestor;
import com.rased.assistant.application.Explainer;
import com.rased.assistant.application.HybridRetriever;
import com.rased.assistant.domain.CaseFacts;
import com.rased.assistant.domain.Citation;
import com.rased.assistant.domain.PromptBuilder;
import com.rased.assistant.domain.Source;
import com.rased.assistant.domain.Viewer;
import com.rased.assistant.port.Assistant;
import java.io.IOException;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the RAG golden set (eval/rag/golden-set.json, T-5.7) through the real assistant: corpus
 * ingested with the real embedding model, the real retriever, prompt builder, chat model and
 * citation guard. Writes one JSON line per question for {@code eval/rag/run.py}, which scores
 * them with Ragas (TC-21, NFR-AI-01).
 *
 * <p>Not part of the normal build: it runs only when {@code RAG_EVAL_OUT} is set and Ollama is
 * reachable at {@code OLLAMA_URL}. {@code RAG_EVAL_SHARD} / {@code RAG_EVAL_SHARDS} split the
 * set so CI can run it on several machines at once.
 */
@SpringBootTest(
        properties = {
            "rased.assistant.ollama.url=${OLLAMA_URL:http://localhost:11434}",
            "rased.assistant.fallback=none",
            "rased.assistant.timeout=${RAG_EVAL_TIMEOUT:900s}",
            "rased.assistant.embedding.timeout=120s"
        })
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
@EnabledIfEnvironmentVariable(named = "RAG_EVAL_OUT", matches = ".+")
class GoldenSetRun {

    /**
     * Citation marks, and "according to source [4]," which reads as a broken sentence once the
     * mark is gone; the judge scores the plain text.
     */
    private static final Pattern MARKS = Pattern.compile(
            "(?i)(according to|as stated in|per)\\s+(the\\s+)?(source|policy)?\\s*(\\[\\d+(,\\s*\\d+)*])+,?\\s*"
                    + "|\\s*(\\[\\d+(,\\s*\\d+)*])+");

    private static final Pattern SOURCE_LINE = Pattern.compile("^\\[(\\d+)] (PAYMENT|EVIDENCE|POLICY) (.*)$");

    @Autowired
    CorpusIngestor corpus;

    @Autowired
    HybridRetriever retriever;

    @Autowired
    Assistant model;

    /** Same retriever and model as the app, with a fixed nonce so a rerun sends the same prompts. */
    Explainer explainer;

    @Autowired
    JsonMapper json;

    @Test
    void answerTheGoldenSet() throws IOException {
        explainer = new Explainer(retriever, model, () -> "0123456789ab");
        CorpusIngestor.Report report = corpus.ingest();
        assertThat(report.modelDown()).as("embedding model reachable").isFalse();
        assertThat(report.refused()).isEmpty();

        Path setFile = Path.of(env("RAG_EVAL_SET", "../eval/rag/golden-set.json"));
        JsonNode set = json.readTree(Files.readString(setFile));
        int shard = Integer.parseInt(env("RAG_EVAL_SHARD", "0"));
        int shards = Integer.parseInt(env("RAG_EVAL_SHARDS", "1"));
        Path out = Path.of(System.getenv("RAG_EVAL_OUT"));
        Files.createDirectories(out.toAbsolutePath().getParent());

        int index = 0;
        try (Writer w = Files.newBufferedWriter(out, StandardCharsets.UTF_8)) {
            for (JsonNode q : set.get("questions")) {
                if (index++ % shards != shard) {
                    continue;
                }
                w.write(json.writeValueAsString(answer(set, q)));
                w.write('\n');
                w.flush();
            }
        }
    }

    private Map<String, Object> answer(JsonNode set, JsonNode q) {
        CaseFacts facts = facts(set.get("cases").get(q.get("case").asString()));
        String question = q.get("question").isNull() ? null : q.get("question").asString();
        var task = PromptBuilder.Task.valueOf(q.get("task").asString());
        var viewer = new Viewer(
                "golden-" + q.get("role").asString(), Set.of(q.get("role").asString()));

        long start = System.nanoTime();
        Explainer.Result r = explainer.answer(task, facts, question, viewer);
        double seconds = (System.nanoTime() - start) / 1e9;

        var row = new LinkedHashMap<String, Object>();
        row.put("id", q.get("id").asString());
        row.put("task", task.name());
        // Ragas needs a question; for a report it is the instruction the model was given.
        row.put("question", question != null ? question : "Draft the suspicious activity report for this case.");
        row.put("reference", q.get("reference").asString());
        row.put("answerable", q.get("answerable").asBoolean());
        row.put("answer", r.answer().text());
        row.put("answerPlain", MARKS.matcher(r.answer().text()).replaceAll("").strip());
        row.put("dontKnow", r.answer().dontKnow());
        row.put("contexts", contexts(r.prompt().user()));
        row.put("retrievedSources", r.corpusSources().stream().map(Source::ref).toList());
        row.put(
                "citedSources",
                r.answer().citations().stream().map(Citation::ref).toList());
        row.put("expectedSources", strings(q.get("sources")));
        row.put("forbiddenSources", strings(q.get("forbiddenSources")));
        row.put("modelVersion", r.completion().modelVersion());
        row.put("tokens", r.completion().totalTokens());
        row.put("seconds", Math.round(seconds * 10) / 10.0);
        return row;
    }

    /**
     * What the model was given, as Ragas "retrieved contexts": each numbered source, and the
     * payment data from the DATA block (without the question).
     */
    static List<String> contexts(String user) {
        var contexts = new ArrayList<String>();
        var data = new StringBuilder();
        boolean inData = false;
        for (String line : user.split("\n")) {
            var m = SOURCE_LINE.matcher(line);
            if (line.startsWith("<DATA-")) {
                inData = true;
            } else if (line.startsWith("</DATA-")) {
                inData = false;
            } else if (inData) {
                if (!line.startsWith("analyst question:")) {
                    data.append(line).append('\n');
                }
            } else if (m.matches() && !m.group(2).equals("PAYMENT")) {
                contexts.add(m.group(3));
            }
        }
        if (!data.isEmpty()) {
            contexts.add(data.toString().strip());
        }
        return contexts;
    }

    private static CaseFacts facts(JsonNode c) {
        var evidence = new ArrayList<CaseFacts.NameEvidence>();
        for (JsonNode e : c.get("evidence")) {
            evidence.add(new CaseFacts.NameEvidence(
                    e.get("party").asString(),
                    e.get("listVersion").asString(),
                    e.get("entryRef").asString(),
                    e.get("matchedName").asString(),
                    e.get("tokensMatched").asInt(),
                    e.get("tokensTotal").asInt(),
                    e.get("matcherScores").asString(),
                    new BigDecimal(e.get("finalScore").asString()),
                    e.get("hit").asBoolean(),
                    strings(e.get("adjustments"))));
        }
        var rules = new ArrayList<CaseFacts.RuleHit>();
        for (JsonNode h : c.get("ruleHits")) {
            rules.add(new CaseFacts.RuleHit(h.get(0).asString(), h.get(1).asString()));
        }
        JsonNode p = c.get("payment");
        var payment = new CaseFacts.Payment(
                new BigDecimal(p.get("amount").asString()),
                p.get("currency").asString(),
                p.get("channel").asString(),
                p.get("reference").asString(),
                p.get("message").isNull()
                        ? Optional.empty()
                        : Optional.of(p.get("message").asString()),
                party(p.get("debtor")),
                party(p.get("creditor")));
        return new CaseFacts(
                UUID.nameUUIDFromBytes(c.toString().getBytes(StandardCharsets.UTF_8)),
                c.get("status").asString(),
                new BigDecimal(c.get("riskScore").asString()),
                strings(c.get("holdReasons")),
                c.get("versions").asString(),
                evidence,
                rules,
                Optional.of(payment));
    }

    private static CaseFacts.Party party(JsonNode p) {
        return new CaseFacts.Party(
                p.get(0).asString(), p.get(1).asString(), p.get(2).asString());
    }

    private static List<String> strings(JsonNode array) {
        var list = new ArrayList<String>();
        array.forEach(n -> list.add(n.asString()));
        return list;
    }

    private static String env(String name, String fallback) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? fallback : v;
    }
}
