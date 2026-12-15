package com.rased.audit.adapter.in;

import com.rased.audit.application.ReplayService;
import com.rased.audit.application.ReplayService.Replay;
import com.rased.intake.api.PaymentDetails;
import com.rased.screening.api.ReplayReport;
import com.rased.screening.api.RuleHitDetails;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/v1/decisions/{decisionId}/replay} (US-25, FR-AUD-03): runs a past decision again
 * with the versions it recorded and says whether the result is identical. Admin only (see {@code
 * SecurityConfiguration}). Stores nothing; the same answer as {@code java -jar rased.jar replay}.
 */
@RestController
@RequestMapping("/api/v1/decisions")
class ReplayController {

    private final ReplayService replays;

    ReplayController(ReplayService replays) {
        this.replays = replays;
    }

    @PostMapping("/{decisionId}/replay")
    ResponseEntity<?> replay(@PathVariable UUID decisionId) {
        return replays.replay(decisionId)
                .<ResponseEntity<?>>map(r -> ResponseEntity.ok(ReplayResponse.of(r)))
                .orElseGet(() -> {
                    ProblemDetail p =
                            ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "No decision with this id.");
                    p.setType(URI.create("https://rased.example/problems/not-found"));
                    p.setTitle("Not found");
                    return ResponseEntity.status(HttpStatus.NOT_FOUND)
                            .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                            .body(p);
                });
    }

    record ReplayResponse(
            String status,
            boolean identical,
            UUID decisionId,
            UUID paymentId,
            Instant decidedAt,
            Inputs inputs,
            Versions versions,
            List<RuleHitDetails> ruleHits,
            ReplayReport.Outcome original,
            ReplayReport.Outcome replayed,
            List<String> differences,
            String note) {

        static ReplayResponse of(Replay r) {
            ReplayReport report = r.report();
            PaymentDetails p = r.payment();
            return new ReplayResponse(
                    report.status().name(),
                    report.status() == ReplayReport.Status.IDENTICAL,
                    report.decisionId(),
                    report.paymentId(),
                    r.decision().decidedAt(),
                    new Inputs(
                            party(p.debtor()),
                            party(p.creditor()),
                            p.amount(),
                            p.currency(),
                            p.channel(),
                            p.receivedAt()),
                    new Versions(
                            report.listVersions(),
                            report.ruleVersion(),
                            report.modelVersion(),
                            report.monitoringVersion()),
                    report.ruleHits(),
                    report.original(),
                    report.replayed().orElse(null),
                    report.differences(),
                    report.note());
        }

        private static Party party(PaymentDetails.Party p) {
            return new Party(
                    p.name(),
                    p.accountMasked(),
                    p.country(),
                    p.birthYear().orElse(null),
                    p.nationality().orElse(null));
        }
    }

    record Inputs(
            Party debtor, Party creditor, BigDecimal amount, String currency, String channel, Instant receivedAt) {}

    record Party(String name, String accountMasked, String country, Integer birthYear, String nationality) {}

    record Versions(List<String> lists, String rules, String model, String monitoring) {}
}
