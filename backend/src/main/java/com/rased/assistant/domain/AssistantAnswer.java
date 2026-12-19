package com.rased.assistant.domain;

import java.util.List;

/**
 * An answer after the {@link CitationGuard}: every sentence left cites a source, or the answer is
 * {@link #I_DONT_KNOW}.
 *
 * @param citations only the sources the answer actually cites
 * @param droppedSentences sentences removed because they cited nothing valid
 */
public record AssistantAnswer(String text, List<Citation> citations, boolean dontKnow, int droppedSentences) {

    public static final String I_DONT_KNOW = "I don't know based on the available sources.";

    public AssistantAnswer {
        citations = List.copyOf(citations);
    }

    public static AssistantAnswer dontKnow(int dropped) {
        return new AssistantAnswer(I_DONT_KNOW, List.of(), true, dropped);
    }
}
