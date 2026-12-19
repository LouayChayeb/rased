package com.rased.cases.port;

import com.rased.cases.domain.Approval;
import com.rased.cases.domain.CaseAction;
import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Storage of cases, their actions and approvals. */
public interface CaseStore {

    /**
     * Saves a new case unless one already exists for its decision. Returns false when it did
     * (the same event delivered twice), so each Hold gives exactly one case (AC-US-13.1).
     */
    boolean saveIfNew(ReviewCase c);

    /** One page of cases in these statuses, highest risk first, then oldest first (AC-US-13.2). */
    Page queue(Set<CaseStatus> statuses, int page, int size);

    Optional<ReviewCase> find(UUID caseId);

    /** How many cases are in each status now; statuses with none are left out. */
    Map<CaseStatus, Long> countByStatus();

    /**
     * Saves the case's new status if nobody changed it since it was read ({@code c.version()});
     * returns false when someone did (optimistic locking).
     */
    boolean updateStatus(ReviewCase c);

    void saveAction(CaseAction action);

    void saveApproval(Approval approval);

    Optional<Approval> findApproval(UUID approvalId);

    /** Records the checker's decision on a pending approval; false when it was already decided. */
    boolean saveDecision(Approval decided);

    /** Approvals still waiting for a checker, oldest first, with what a supervisor needs to see. */
    List<PendingApproval> pendingApprovals();

    /** The case's actions, oldest first. */
    List<CaseAction> actions(UUID caseId);

    /** The case's approvals, pending or decided, oldest first. */
    List<Approval> approvals(UUID caseId);

    /** Saves (or replaces) the case's report draft. */
    void saveReportDraft(UUID caseId, ReportDraft draft);

    Optional<ReportDraft> reportDraft(UUID caseId);

    /** The analyst's edited suspicious-activity report; never sent outside Rased. */
    record ReportDraft(String text, String updatedBy, java.time.Instant updatedAt) {}

    record Page(List<ReviewCase> items, int page, int size, long total) {}

    record PendingApproval(Approval approval, ReviewCase reviewCase, String makerComment) {}
}
