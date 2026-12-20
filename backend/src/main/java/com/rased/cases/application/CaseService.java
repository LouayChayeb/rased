package com.rased.cases.application;

import com.rased.cases.api.ApprovalDecided;
import com.rased.cases.api.CaseActionTaken;
import com.rased.cases.domain.Approval;
import com.rased.cases.domain.CaseAction;
import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import com.rased.screening.api.DecisionMade;
import com.rased.shared.Ids;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cases from opening to closing: opens one for every held payment (US-13), records clear and
 * escalate (US-14) and runs the four-eyes approval for risky actions (US-15). Every action is
 * published as an event in the same transaction, so the audit log gets each one.
 */
@Service
public class CaseService {

    private static final Logger LOG = LoggerFactory.getLogger(CaseService.class);
    public static final int MAX_PAGE_SIZE = 200;

    private final CaseStore store;
    private final MeterRegistry meters;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final BigDecimal highRisk;

    public CaseService(
            CaseStore store,
            MeterRegistry meters,
            ApplicationEventPublisher events,
            Clock clock,
            @Value("${rased.cases.high-risk-threshold:0.85}") BigDecimal highRisk) {
        this.store = store;
        this.meters = meters;
        this.events = events;
        this.clock = clock;
        this.highRisk = highRisk;
    }

    /** Opens a case when the decision is a Hold (FR-CAS-01); a Pass needs none. */
    @Transactional
    public void onDecision(DecisionMade decision) {
        if (!"HOLD".equals(decision.outcome())) {
            return;
        }
        var c = ReviewCase.open(
                Ids.newId(),
                decision.decisionId(),
                decision.paymentId(),
                new BigDecimal(decision.riskScore()),
                decision.holdReasons(),
                decision.decidedAt());
        if (store.saveIfNew(c)) {
            meters.counter("rased.cases.opened").increment();
            LOG.info("case.opened case={} decision={} reasons={}", c.id(), decision.decisionId(), c.holdReasons());
        }
    }

    /**
     * The alert queue. Without statuses: the cases that still need work ({@link
     * CaseStatus#isOpen()}).
     */
    public CaseStore.Page queue(Set<CaseStatus> statuses, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("page must be >= 0 and size between 1 and " + MAX_PAGE_SIZE);
        }
        Set<CaseStatus> wanted =
                statuses == null || statuses.isEmpty() ? EnumSet.of(CaseStatus.OPEN, CaseStatus.IN_REVIEW) : statuses;
        return store.queue(wanted, page, size);
    }

    /** The case after an action, and the approval it now waits for, if any. */
    public record ActionResult(UUID caseId, CaseStatus status, Optional<UUID> approvalId) {}

    /** Clear or escalate with a comment (US-14); risky ones wait for a supervisor (US-15). */
    @Transactional
    public ActionResult act(UUID caseId, CaseAction.Kind kind, String comment, String actor) {
        ReviewCase c = store.find(caseId).orElseThrow(() -> new CaseNotFoundException(caseId));
        Instant now = now();
        ReviewCase.Outcome outcome = c.act(kind, actor, comment, highRisk, Ids.newId(), Ids.newId(), now);
        if (!store.updateStatus(outcome.updated())) {
            throw new ConcurrentChangeException(caseId);
        }
        store.saveAction(outcome.action());
        outcome.approval().ifPresent(store::saveApproval);
        events.publishEvent(new CaseActionTaken(
                c.id(),
                c.paymentId(),
                outcome.action().id(),
                kind.name(),
                actor,
                outcome.action().risky(),
                outcome.updated().status().name(),
                sha256(outcome.action().comment()),
                now));
        if (c.status().isOpen() && !outcome.updated().status().isOpen()) {
            // Review time (NFR-OBS-01): from the hold to the analyst's decision, approval or not.
            meters.timer(
                            "rased.cases.review",
                            "result",
                            outcome.updated().status().name())
                    .record(Duration.between(c.openedAt(), now));
        }
        meters.counter(
                        "rased.cases.actions",
                        "action",
                        kind.name(),
                        "risky",
                        String.valueOf(outcome.action().risky()))
                .increment();
        LOG.info(
                "case.action case={} action={} risky={} status={}",
                c.id(),
                kind,
                outcome.action().risky(),
                outcome.updated().status());
        return new ActionResult(
                c.id(), outcome.updated().status(), outcome.approval().map(Approval::id));
    }

    /** Longest report draft accepted. */
    public static final int MAX_REPORT_CHARS = 20_000;

    /**
     * Saves the analyst's edited report draft (US-21) and marks the case REPORT_DRAFTED. Only for
     * an escalated case (AC-US-21.1). The draft stays in Rased: nothing sends it anywhere. The audit
     * chain gets a {@code CASE_REPORT_DRAFTED} entry with the text's SHA-256, not the text.
     */
    @Transactional
    public CaseStatus saveReportDraft(UUID caseId, String text, String actor) {
        if (text == null || text.isBlank() || text.length() > MAX_REPORT_CHARS) {
            throw new IllegalArgumentException("report draft must be 1 to " + MAX_REPORT_CHARS + " characters");
        }
        ReviewCase c = store.find(caseId).orElseThrow(() -> new CaseNotFoundException(caseId));
        ReviewCase updated = c.reportDrafted();
        if (!store.updateStatus(updated)) {
            throw new ConcurrentChangeException(caseId);
        }
        Instant now = now();
        store.saveReportDraft(caseId, new CaseStore.ReportDraft(text, actor, now));
        events.publishEvent(new CaseActionTaken(
                c.id(),
                c.paymentId(),
                Ids.newId(),
                "REPORT_DRAFTED",
                actor,
                false,
                updated.status().name(),
                sha256(text),
                now));
        LOG.info("case.report_drafted case={}", c.id());
        return updated.status();
    }

    /** The saved report draft, if any. */
    public Optional<CaseStore.ReportDraft> reportDraft(UUID caseId) {
        store.find(caseId).orElseThrow(() -> new CaseNotFoundException(caseId));
        return store.reportDraft(caseId);
    }

    /** Approvals waiting for a supervisor. */
    public List<CaseStore.PendingApproval> pendingApprovals() {
        return store.pendingApprovals();
    }

    /**
     * A supervisor approves or rejects a risky action. The maker can never decide their own
     * (four-eyes, AC-US-15.2): {@link Approval#decide} refuses it.
     */
    @Transactional
    public ActionResult decide(UUID approvalId, Approval.Result result, String comment, String checker) {
        Approval pending = store.findApproval(approvalId).orElseThrow(() -> new ApprovalNotFoundException(approvalId));
        Instant now = now();
        Approval decided = pending.decide(checker, result, comment, now);
        ReviewCase c = store.find(pending.caseId()).orElseThrow(() -> new CaseNotFoundException(pending.caseId()));
        ReviewCase updated = c.afterApproval(decided);
        if (!store.saveDecision(decided) || !store.updateStatus(updated)) {
            throw new ConcurrentChangeException(c.id());
        }
        Approval.Decision d = decided.decision().orElseThrow();
        events.publishEvent(new ApprovalDecided(
                approvalId,
                c.id(),
                c.paymentId(),
                decided.proposed().name(),
                decided.maker(),
                d.checker(),
                d.result().name(),
                updated.status().name(),
                sha256(d.comment()),
                now));
        meters.counter("rased.cases.approvals", "result", result.name()).increment();
        LOG.info("case.approval case={} approval={} result={} status={}", c.id(), approvalId, result, updated.status());
        return new ActionResult(c.id(), updated.status(), Optional.of(approvalId));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** No case with this id. */
    public static final class CaseNotFoundException extends RuntimeException {
        public CaseNotFoundException(UUID id) {
            super("no case " + id);
        }
    }

    /** No approval with this id. */
    public static final class ApprovalNotFoundException extends RuntimeException {
        public ApprovalNotFoundException(UUID id) {
            super("no approval " + id);
        }
    }

    /** Someone else changed the case between reading and saving; the caller should reload. */
    public static final class ConcurrentChangeException extends RuntimeException {
        public ConcurrentChangeException(UUID id) {
            super("case " + id + " was changed by someone else");
        }
    }
}
