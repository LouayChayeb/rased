package com.rased.assistant.port;

import com.rased.assistant.domain.Completion;
import com.rased.assistant.domain.ModelUnavailableException;
import com.rased.assistant.domain.Prompt;

/**
 * The one interface to a chat model (ADR-0004). Adapters: Ollama on the laptop (main) and the
 * Gemini API free tier (cloud). Nothing outside {@code adapter.out} knows which one answers.
 */
public interface Assistant {

    /**
     * Sends the prompt and waits for the whole answer.
     *
     * @throws ModelUnavailableException if the model cannot answer
     */
    Completion complete(Prompt prompt);
}
