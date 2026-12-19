package com.rased.assistant.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.assistant.api.AssistantInteracted;
import com.rased.assistant.domain.CorpusManifest;
import com.rased.assistant.domain.Interaction;
import com.rased.assistant.domain.Prompt;
import com.rased.assistant.domain.PromptBuilder;
import com.rased.assistant.domain.Source;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InteractionRecorderTest {

    @Test
    void savesTheInteractionAndPublishesItsHashesForTheAudit() {
        List<Interaction> saved = new ArrayList<>();
        List<Object> published = new ArrayList<>();
        var recorder = new InteractionRecorder(saved::add, published::add);
        var source = new Source(UUID.randomUUID(), "corpus/screening-policy.md", "4.2", "Holds", "text", "abc", 1);
        var i = new Interaction(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "analyst1",
                PromptBuilder.Task.EXPLAIN,
                "Why?",
                new Prompt("sys", "user", 400),
                "f".repeat(64),
                List.of(source),
                "ollama:llama3.2:3b@a80c4f17acd5",
                "Held for a sanctions hit [3].",
                false,
                true,
                850,
                Instant.parse("2026-12-19T10:00:00Z"));

        recorder.record(i);

        assertThat(saved).containsExactly(i);
        var event = (AssistantInteracted) published.getFirst();
        assertThat(event.interactionId()).isEqualTo(i.id());
        assertThat(event.task()).isEqualTo("EXPLAIN");
        assertThat(event.sourceRefs()).containsExactly("corpus/screening-policy.md#4.2");
        assertThat(event.answerSha256())
                .isEqualTo(CorpusManifest.sha256(i.answer().getBytes(StandardCharsets.UTF_8)));
        assertThat(event.injectionFlagged()).isTrue();
        assertThat(event.tokensUsed()).isEqualTo(850);
    }
}
