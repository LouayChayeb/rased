package com.rased.assistant.application;

import com.rased.assistant.api.AssistantInteracted;
import com.rased.assistant.domain.CorpusManifest;
import com.rased.assistant.domain.Interaction;
import com.rased.assistant.domain.Source;
import com.rased.assistant.port.InteractionLog;
import java.nio.charset.StandardCharsets;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps every assistant answer (T-5.9, FR-AUD-04, AC-US-20.4): the row in {@code
 * assistant_interaction} and the event for the audit chain are written in one transaction, so
 * neither exists without the other. Spring Modulith keeps the event until the audit listener has
 * written it, also across a restart.
 */
public class InteractionRecorder {

    private final InteractionLog log;
    private final ApplicationEventPublisher events;

    public InteractionRecorder(InteractionLog log, ApplicationEventPublisher events) {
        this.log = log;
        this.events = events;
    }

    @Transactional
    public void record(Interaction i) {
        log.save(i);
        events.publishEvent(new AssistantInteracted(
                i.id(),
                i.caseId(),
                i.userId(),
                i.task().name(),
                i.promptHash(),
                i.sources().stream().map(Source::ref).toList(),
                i.modelVersion(),
                CorpusManifest.sha256(i.answer().getBytes(StandardCharsets.UTF_8)),
                i.dontKnow(),
                i.injectionFlagged(),
                i.tokensUsed(),
                i.at()));
    }
}
