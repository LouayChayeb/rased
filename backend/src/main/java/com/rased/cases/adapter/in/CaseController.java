package com.rased.cases.adapter.in;

import com.rased.cases.application.CaseService;
import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/v1/cases}: the alert queue for analysts and supervisors, highest risk first
 * (US-13). Example: {@code /api/v1/cases?status=OPEN&status=IN_REVIEW&page=0&size=50}.
 */
@RestController
@RequestMapping("/api/v1/cases")
class CaseController {

    private final CaseService cases;

    CaseController(CaseService cases) {
        this.cases = cases;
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
}
