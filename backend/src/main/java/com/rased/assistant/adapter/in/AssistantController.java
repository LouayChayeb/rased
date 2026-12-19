package com.rased.assistant.adapter.in;

import com.rased.assistant.application.AssistantService;
import com.rased.assistant.application.Explainer;
import com.rased.assistant.domain.Citation;
import com.rased.assistant.domain.Viewer;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The assistant's only two endpoints (API_SPECIFICATION "Assistant"). Both return text; there is
 * deliberately no assistant endpoint that changes a case (FR-AST-04, AC-US-22.1).
 *
 * <ul>
 *   <li>{@code POST /api/v1/cases/{caseId}/assistant/explain} {@code {"question": "..."}}
 *       (question optional): analyst, supervisor.
 *   <li>{@code POST /api/v1/cases/{caseId}/assistant/draft-report}: analyst, escalated cases only.
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/cases/{caseId}/assistant")
class AssistantController {

    private final AssistantService assistant;

    AssistantController(AssistantService assistant) {
        this.assistant = assistant;
    }

    record ExplainRequest(String question) {}

    record CitationResponse(int id, String kind, String ref, String version) {

        static CitationResponse of(Citation c) {
            return new CitationResponse(
                    c.id(), c.kind().name(), c.ref(), c.version().orElse(null));
        }
    }

    /**
     * @param answer plain text; shown escaped, never as HTML (AC-US-20.5)
     * @param injectionFlagged instruction-like text found in the payment's fields (T-5.8)
     */
    record AnswerResponse(
            String answer,
            List<CitationResponse> citations,
            boolean dontKnow,
            boolean injectionFlagged,
            String modelVersion,
            UUID interactionId) {

        static AnswerResponse of(AssistantService.Answer a) {
            Explainer.Result r = a.result();
            return new AnswerResponse(
                    r.answer().text(),
                    r.answer().citations().stream().map(CitationResponse::of).toList(),
                    r.answer().dontKnow(),
                    r.injectionFlagged(),
                    r.completion().modelVersion(),
                    a.interactionId());
        }
    }

    @PostMapping("/explain")
    AnswerResponse explain(
            @PathVariable UUID caseId, @RequestBody(required = false) ExplainRequest request, Authentication user) {
        String question = request == null ? null : request.question();
        return AnswerResponse.of(assistant.explain(caseId, question, viewer(user)));
    }

    @PostMapping("/draft-report")
    AnswerResponse draftReport(@PathVariable UUID caseId, Authentication user) {
        return AnswerResponse.of(assistant.draftReport(caseId, viewer(user)));
    }

    /** Roles from the token ({@code ROLE_analyst} → {@code analyst}); never from the request. */
    static Viewer viewer(Authentication user) {
        Set<String> roles = user.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring(5))
                .collect(Collectors.toSet());
        return new Viewer(user.getName(), roles);
    }
}
