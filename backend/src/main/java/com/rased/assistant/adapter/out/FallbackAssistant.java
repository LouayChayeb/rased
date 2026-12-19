package com.rased.assistant.adapter.out;

import com.rased.assistant.domain.Completion;
import com.rased.assistant.domain.ModelUnavailableException;
import com.rased.assistant.domain.Prompt;
import com.rased.assistant.port.Assistant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Asks the main model and, only when it can't answer, the fallback (e.g. Ollama not started on the
 * laptop, so Gemini answers). The answer's {@code modelVersion} says which one it was.
 */
public class FallbackAssistant implements Assistant {

    private static final Logger LOG = LoggerFactory.getLogger(FallbackAssistant.class);

    private final Assistant main;
    private final Assistant fallback;

    public FallbackAssistant(Assistant main, Assistant fallback) {
        this.main = main;
        this.fallback = fallback;
    }

    @Override
    public Completion complete(Prompt prompt) {
        try {
            return main.complete(prompt);
        } catch (ModelUnavailableException first) {
            LOG.warn("Main model unavailable ({}); asking the fallback", first.getMessage());
            try {
                return fallback.complete(prompt);
            } catch (ModelUnavailableException second) {
                second.addSuppressed(first);
                throw new ModelUnavailableException(
                        "no model could answer: " + first.getMessage() + "; " + second.getMessage(), second);
            }
        }
    }
}
