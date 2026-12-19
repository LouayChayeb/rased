package com.rased.assistant.application;

import com.rased.assistant.domain.AssistantAnswer;
import com.rased.assistant.domain.CaseFacts;
import com.rased.assistant.domain.CitationGuard;
import com.rased.assistant.domain.Completion;
import com.rased.assistant.domain.CorpusManifest;
import com.rased.assistant.domain.InjectionDetector;
import com.rased.assistant.domain.Prompt;
import com.rased.assistant.domain.PromptBuilder;
import com.rased.assistant.domain.Source;
import com.rased.assistant.domain.Viewer;
import com.rased.assistant.port.Assistant;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;

/**
 * One assistant answer, start to finish (T-5.4): retrieve the corpus sections the user may see,
 * build the prompt with the case's DATA block, ask the model, and keep only cited sentences.
 * Read-only: it returns text and touches nothing else (FR-AST-04).
 */
public class Explainer {

    /** Corpus sections given to the model; a small local model handles a few well. */
    static final int CORPUS_SOURCES = 4;

    /**
     * @param prompt the exact prompt sent, kept in the interaction log (T-5.9)
     * @param promptHash SHA-256 of the exact prompt sent
     * @param corpusSources the retrieved sections that were in the prompt
     * @param injection instruction-like text found in the payment's fields (FR-AST-07)
     */
    public record Result(
            AssistantAnswer answer,
            Completion completion,
            Prompt prompt,
            String promptHash,
            List<Source> corpusSources,
            List<InjectionDetector.Finding> injection) {

        public boolean injectionFlagged() {
            return !injection.isEmpty();
        }
    }

    private final HybridRetriever retriever;
    private final Assistant model;
    private final Supplier<String> nonces;

    public Explainer(HybridRetriever retriever, Assistant model) {
        this(retriever, model, Explainer::randomNonce);
    }

    /** With a fixed nonce, for the golden-set run (T-5.7): the same question gives the same prompt. */
    public Explainer(HybridRetriever retriever, Assistant model, Supplier<String> nonces) {
        this.retriever = retriever;
        this.model = model;
        this.nonces = nonces;
    }

    public Result answer(PromptBuilder.Task task, CaseFacts facts, String question, Viewer viewer) {
        // The hold reasons join the search, so their rule and policy sections are found even for a
        // vague question ("why?").
        String query = (question == null ? "" : question) + " " + String.join(" ", facts.holdReasons())
                + (task == PromptBuilder.Task.DRAFT_REPORT ? " suspicious activity report" : "");
        List<Source> corpus =
                retriever.retrieve(query.strip(), viewer, CORPUS_SOURCES).sources();
        PromptBuilder.Built built = PromptBuilder.build(task, facts, question, corpus, nonces.get());
        Completion completion = model.complete(built.prompt());
        AssistantAnswer answer =
                CitationGuard.check(completion.text(), built.sources(), java.util.Set.copyOf(facts.holdReasons()));
        String hash = CorpusManifest.sha256(
                (built.prompt().system() + "\n\n" + built.prompt().user()).getBytes(StandardCharsets.UTF_8));
        return new Result(answer, completion, built.prompt(), hash, corpus, built.injection());
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private static String randomNonce() {
        byte[] b = new byte[6];
        RANDOM.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }
}
