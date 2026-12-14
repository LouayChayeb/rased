package com.rased.cases.adapter.in;

import com.rased.cases.application.CaseDetailService;
import com.rased.cases.application.CaseService;
import com.rased.cases.domain.CaseAction;
import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cases for analysts and supervisors.
 *
 * <ul>
 *   <li>{@code GET /api/v1/cases}: the alert queue, highest risk first (US-13), e.g. {@code
 *       ?status=OPEN&status=IN_REVIEW&page=0&size=50}.
 *   <li>{@code POST /api/v1/cases/{caseId}/actions}: clear or escalate with a comment (US-14).
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/cases")
class CaseController {

    private final CaseService cases;
    private final CaseDetailService details;

    CaseController(CaseService cases, CaseDetailService details) {
        this.cases = cases;
        this.details = details;
    }

    record CaseSummary(
            UUID caseId, UUID paymentId, String status, String riskScore, List<String> holdReasons, Instant openedAt) {

        static CaseSummary of(ReviewCase c) {
            return new CaseSummary(
                    c.id(),
                    c.paymentId(),
                    c.status().name(),
                    c.riskScore().toPlainString(),
                    c.holdReasons(),
                    c.openedAt());
        }
    }

    record QueuePage(List<CaseSummary> items, int page, int size, long total) {}

    @GetMapping
    QueuePage queue(
            @RequestParam(name = "status", required = false) List<CaseStatus> status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        Set<CaseStatus> statuses = status == null || status.isEmpty() ? Set.of() : EnumSet.copyOf(status);
        CaseStore.Page p = cases.queue(statuses, page, size);
        return new QueuePage(p.items().stream().map(CaseSummary::of).toList(), p.page(), p.size(), p.total());
    }

    record ActionRequest(CaseAction.Kind action, String comment) {}

    record ActionResponse(UUID caseId, String status, UUID approvalId) {

        static ActionResponse of(CaseService.ActionResult r) {
            return new ActionResponse(
                    r.caseId(), r.status().name(), r.approvalId().orElse(null));
        }
    }

    /**
     * The case screen (US-16): payment, names as written and in Latin letters, decision versions,
     * evidence and history.
     */
    @GetMapping("/{caseId}")
    CaseDetailResponse detail(@PathVariable UUID caseId) {
        return CaseDetailResponse.of(details.detail(caseId));
    }

    /** Who acts comes from the token, never from the request body. */
    @PostMapping("/{caseId}/actions")
    ActionResponse act(@PathVariable UUID caseId, @RequestBody ActionRequest request, Authentication user) {
        if (request.action() == null) {
            throw new IllegalArgumentException("action must be CLEAR or ESCALATE");
        }
        return ActionResponse.of(cases.act(caseId, request.action(), request.comment(), user.getName()));
    }
}
