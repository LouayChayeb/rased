package com.rased.cases.adapter.in;

import com.rased.cases.application.CaseService;
import com.rased.cases.domain.Approval;
import com.rased.cases.port.CaseStore;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Four-eyes approvals for supervisors (US-15).
 *
 * <ul>
 *   <li>{@code GET /api/v1/approvals}: risky actions waiting for a second person, oldest first.
 *   <li>{@code POST /api/v1/approvals/{approvalId}}: approve or reject with a comment. The person who
 *       proposed the action gets {@code 403 four-eyes-violation}.
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/approvals")
class ApprovalController {

    private final CaseService cases;

    ApprovalController(CaseService cases) {
        this.cases = cases;
    }

    record PendingApprovalView(
            UUID approvalId,
            UUID caseId,
            UUID paymentId,
            String proposed,
            String maker,
            String makerComment,
            String riskScore,
            List<String> holdReasons,
            Instant requestedAt) {

        static PendingApprovalView of(CaseStore.PendingApproval p) {
            return new PendingApprovalView(
                    p.approval().id(),
                    p.reviewCase().id(),
                    p.reviewCase().paymentId(),
                    p.approval().proposed().name(),
                    p.approval().maker(),
                    p.makerComment(),
                    p.reviewCase().riskScore().toPlainString(),
                    p.reviewCase().holdReasons(),
                    p.approval().requestedAt());
        }
    }

    record DecisionRequest(Approval.Result result, String comment) {}

    @GetMapping
    List<PendingApprovalView> pending() {
        return cases.pendingApprovals().stream().map(PendingApprovalView::of).toList();
    }

    @PostMapping("/{approvalId}")
    CaseController.ActionResponse decide(
            @PathVariable UUID approvalId, @RequestBody DecisionRequest request, Authentication user) {
        if (request.result() == null) {
            throw new IllegalArgumentException("result must be APPROVE or REJECT");
        }
        return CaseController.ActionResponse.of(
                cases.decide(approvalId, request.result(), request.comment(), user.getName()));
    }
}
