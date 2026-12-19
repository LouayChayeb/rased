package com.rased.assistant.application;

import com.rased.assistant.domain.CaseFacts;
import com.rased.assistant.domain.PromptBuilder;
import com.rased.assistant.domain.Viewer;
import com.rased.assistant.port.CaseFactsLookup;
import java.util.UUID;

/**
 * The two things the assistant does for a case (T-5.5, FR-AST-01, FR-AST-02). Both only read: the
 * result is text for the analyst; nothing about the case changes (FR-AST-04).
 */
public class AssistantService {

    /** Longest question accepted; longer ones are refused, not cut. */
    public static final int MAX_QUESTION_CHARS = 500;

    private final CaseFactsLookup cases;
    private final Explainer explainer;

    public AssistantService(CaseFactsLookup cases, Explainer explainer) {
        this.cases = cases;
        this.explainer = explainer;
    }

    /** Explains why the case's payment was held, or answers the analyst's question about it. */
    public Explainer.Result explain(UUID caseId, String question, Viewer viewer) {
        if (question != null && question.length() > MAX_QUESTION_CHARS) {
            throw new IllegalArgumentException("question longer than " + MAX_QUESTION_CHARS + " characters");
        }
        CaseFacts facts = cases.find(caseId).orElseThrow(() -> new CaseNotFoundException(caseId));
        return explainer.answer(PromptBuilder.Task.EXPLAIN, facts, question, viewer);
    }

    /**
     * Drafts a suspicious activity report for the analyst to edit (AC-US-21.1): only for an
     * escalated case, and returned as text only; it is never saved or sent from here.
     */
    public Explainer.Result draftReport(UUID caseId, Viewer viewer) {
        CaseFacts facts = cases.find(caseId).orElseThrow(() -> new CaseNotFoundException(caseId));
        if (!facts.status().equals("ESCALATED") && !facts.status().equals("REPORT_DRAFTED")) {
            throw new NotEscalatedException(caseId, facts.status());
        }
        return explainer.answer(PromptBuilder.Task.DRAFT_REPORT, facts, null, viewer);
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
