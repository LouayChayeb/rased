package com.rased.assistant.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.assistant.domain.Completion;
import com.rased.assistant.domain.ModelUnavailableException;
import com.rased.assistant.domain.Prompt;
import com.rased.assistant.port.Assistant;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class FallbackAssistantTest {

    private static final Prompt PROMPT = new Prompt("s", "u", 10);

    private static Assistant answering(String version, AtomicInteger calls) {
        return p -> {
            calls.incrementAndGet();
            return new Completion("ok", version, 1, 1);
        };
    }

    private static Assistant down(String why) {
        return p -> {
            throw new ModelUnavailableException(why);
        };
    }

    @Test
    void theFallbackIsNotAskedWhenTheMainModelAnswers() {
        var fallbackCalls = new AtomicInteger();
        var a = new FallbackAssistant(answering("ollama:x", new AtomicInteger()), answering("gemini:y", fallbackCalls));

        assertThat(a.complete(PROMPT).modelVersion()).isEqualTo("ollama:x");
        assertThat(fallbackCalls).hasValue(0);
    }

    @Test
    void theFallbackAnswersWhenTheMainModelIsDown() {
        var a = new FallbackAssistant(down("Ollama unreachable"), answering("gemini:y", new AtomicInteger()));

        assertThat(a.complete(PROMPT).modelVersion()).isEqualTo("gemini:y");
    }

    @Test
    void bothDownNamesBothReasons() {
        var a = new FallbackAssistant(down("Ollama unreachable"), down("Gemini quota"));

        assertThatThrownBy(() -> a.complete(PROMPT))
                .isInstanceOf(ModelUnavailableException.class)
                .hasMessageContaining("Ollama unreachable")
                .hasMessageContaining("Gemini quota");
    }
}
