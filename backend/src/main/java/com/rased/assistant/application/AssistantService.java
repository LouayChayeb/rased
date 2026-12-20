package com.rased.assistant.application;

import com.rased.assistant.domain.CaseFacts;
import com.rased.assistant.domain.Interaction;
import com.rased.assistant.domain.PromptBuilder;
import com.rased.assistant.domain.Viewer;
import com.rased.assistant.port.CaseFactsLookup;
import com.rased.assistant.port.UsageLimiter;
import com.rased.shared.Ids;
import java.time.Clock;
import java.util.UUID;

/**
 * The two things the assistant does for a case (T-5.5, FR-AST-01, FR-AST-02). Both only read: the
 * result is text for the analyst; nothing about the case changes (FR-AST-04). Every answer is
 * logged before it is returned (T-5.9); if the log can't be written, no answer is shown.
 */
public class AssistantService {

    /**
     * @param interactionId the stored interaction (FR-AUD-04)
     */
    public record Answer(UUID interactionId, Explainer.Result result) {}

    /** Longest question accepted; longer ones are refused, not cut. */
    public static final int MAX_QUESTION_CHARS = 500;

    private final CaseFactsLookup cases;
    private final Explainer explainer;
    private final UsageLimiter limiter;
    private final InteractionRecorder recorder;
    private final Clock clock;

    public AssistantService(
            CaseFactsLookup cases,
            Explainer explainer,
            UsageLimiter limiter,
            InteractionRecorder recorder,
            Clock clock) {
        this.cases = cases;
        this.explainer = explainer;
        this.limiter = limiter;
        this.recorder = recorder;
        this.clock = clock;
    }

    /** Explains why the case's payment was held, or answers the analyst's question about it. */
    public Answer explain(UUID caseId, String question, Viewer viewer) {
        if (question != null && question.length() > MAX_QUESTION_CHARS) {
            throw new IllegalArgumentException("question longer than " + MAX_QUESTION_CHARS + " characters");
        }
        limiter.acquire(viewer.userId());
        CaseFacts facts = cases.find(caseId).orElseThrow(() -> new CaseNotFoundException(caseId));
        var task = PromptBuilder.Task.EXPLAIN;
        return logged(caseId, task, question, viewer, explainer.answer(task, facts, question, viewer));
    }

    /**
     * Drafts a suspicious activity report for the analyst to edit (AC-US-21.1): only for an
     * escalated case, and returned as text only; it is never saved or sent from here.
     */
    public Answer draftReport(UUID caseId, Viewer viewer) {
        limiter.acquire(viewer.userId());
        CaseFacts facts = cases.find(caseId).orElseThrow(() -> new CaseNotFoundException(caseId));
        if (!facts.status().equals("ESCALATED") && !facts.status().equals("REPORT_DRAFTED")) {
            throw new NotEscalatedException(caseId, facts.status());
        }
        var task = PromptBuilder.Task.DRAFT_REPORT;
        return logged(caseId, task, null, viewer, explainer.answer(task, facts, null, viewer));
    }

    /**
     * Adds the answer's tokens to the user's daily total and logs the interaction. The limits
     * themselves are checked first thing in each call, before the case is read (FR-AST-06), so a
     * flood of questions is cheap.
     */
    private Answer logged(UUID caseId, PromptBuilder.Task task, String question, Viewer viewer, Explainer.Result r) {
        int tokens = r.completion().totalTokens();
        limiter.recordTokens(viewer.userId(), tokens);
        UUID id = Ids.newId();
        recorder.record(new Interaction(
                id,
                caseId,
                viewer.userId(),
                task,
                question,
                r.prompt(),
                r.promptHash(),
                r.corpusSources(),
                r.completion().modelVersion(),
                r.answer().text(),
                r.answer().dontKnow(),
                r.injectionFlagged(),
                tokens,
                clock.instant()));
        return new Answer(id, r);
    }

    public static class CaseNotFoundException extends RuntimeException {
        public CaseNotFoundException(UUID caseId) {
            super("no case " + caseId);
        }
    }

    public static class NotEscalatedException extends RuntimeException {
        public NotEscalatedException(UUID caseId, String status) {
            super("case " + caseId + " is " + status + "; a report is only drafted for an escalated case");
        }
    }
}
