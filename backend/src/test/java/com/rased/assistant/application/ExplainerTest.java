package com.rased.assistant.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.assistant.domain.AccessScope;
import com.rased.assistant.domain.AssistantAnswer;
import com.rased.assistant.domain.AssistantFixtures;
import com.rased.assistant.domain.Completion;
import com.rased.assistant.domain.Prompt;
import com.rased.assistant.domain.PromptBuilder;
import com.rased.assistant.domain.Source;
import com.rased.assistant.domain.Viewer;
import com.rased.assistant.port.ChunkSearch;
import com.rased.assistant.port.Embedder;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class ExplainerTest {

    private final AtomicReference<String> searched = new AtomicReference<>();
    private final AtomicReference<Prompt> sent = new AtomicReference<>();

    private final ChunkSearch search = new ChunkSearch() {
        @Override
        public List<Source> byKeyword(String query, Set<AccessScope> scopes, int limit) {
            searched.set(query);
            return List.of(AssistantFixtures.policy42());
        }

        @Override
        public List<Source> byVector(float[] q, String model, Set<AccessScope> scopes, int limit) {
            return List.of();
        }
    };

    private final Embedder embedder = new Embedder() {
        @Override
        public float[] embed(String text) {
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

    private Explainer explainer(String modelSays) {
        return new Explainer(
                new HybridRetriever(search, embedder),
                p -> {
                    sent.set(p);
                    return new Completion(modelSays, "ollama:llama3.2:3b@a80c4f17acd5", 900, 40);
                },
                () -> "abcdef12");
    }

    @Test
    void retrievesWithTheHoldReasonsAndKeepsOnlyCitedSentences() {
        var result = explainer("The creditor scored 0.9340 against OFAC entry 900001 [3]. The policy holds at 0.66 [5]."
                        + " It is surely a criminal.")
                .answer(
                        PromptBuilder.Task.EXPLAIN,
                        AssistantFixtures.heldCase("E2E-1", Optional.empty()),
                        "Why?",
                        new Viewer("analyst1", Set.of("analyst")));

        assertThat(searched.get()).isEqualTo("Why? SANCTIONS_MATCH STRUCTURING");
        assertThat(sent.get().user()).contains("<DATA-abcdef12>");
        assertThat(result.answer().text())
                .isEqualTo("The creditor scored 0.9340 against OFAC entry 900001 [3]. The policy holds at 0.66 [5].");
        assertThat(result.answer().citations()).extracting(c -> c.ref()).contains("corpus/screening-policy.md#4.2");
        assertThat(result.completion().modelVersion()).startsWith("ollama:");
        assertThat(result.promptHash()).hasSize(64);
        assertThat(result.corpusSources()).hasSize(1);
    }

    /** AC-US-20.2: nothing supported → the exact "I don't know". */
    @Test
    void anUnsupportedAnswerBecomesIDontKnow() {
        var result = explainer("Bitcoin is a good investment.")
                .answer(
                        PromptBuilder.Task.EXPLAIN,
                        AssistantFixtures.heldCase("E2E-1", Optional.empty()),
                        "Should I buy bitcoin?",
                        new Viewer("analyst1", Set.of("analyst")));

        assertThat(result.answer().text()).isEqualTo(AssistantAnswer.I_DONT_KNOW);
        assertThat(result.answer().citations()).isEmpty();
    }
}
