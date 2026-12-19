package com.rased.cases.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.cases.api.ApprovalDecided;
import com.rased.cases.api.CaseActionTaken;
import com.rased.cases.domain.Approval;
import com.rased.cases.domain.CaseAction;
import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import com.rased.screening.api.DecisionMade;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class CaseServiceTest {

    static class FakeStore implements CaseStore {
        @Override
        public java.util.Map<com.rased.cases.domain.CaseStatus, Long> countByStatus() {
            throw new UnsupportedOperationException();
        }

        final List<ReviewCase> cases = new ArrayList<>();
        Set<CaseStatus> lastStatuses;

        @Override
        public boolean saveIfNew(ReviewCase c) {
            if (cases.stream()
                    .anyMatch(x -> c.decisionId().isPresent()
                            ? x.decisionId().equals(c.decisionId())
                            : x.paymentId().equals(c.paymentId())
                                    && x.listMatch().equals(c.listMatch()))) {
                return false;
            }
            return cases.add(c);
        }

        final Map<UUID, Approval> approvals = new HashMap<>();
        final List<CaseAction> actions = new ArrayList<>();

        @Override
        public Optional<ReviewCase> find(UUID caseId) {
            return cases.stream().filter(c -> c.id().equals(caseId)).findFirst();
        }

        @Override
        public boolean updateStatus(ReviewCase c) {
            for (int i = 0; i < cases.size(); i++) {
                ReviewCase old = cases.get(i);
                if (old.id().equals(c.id())) {
                    if (old.version() != c.version()) {
                        return false;
                    }
                    cases.set(
                            i,
                            new ReviewCase(
                                    c.id(),
                                    c.decisionId(),
                                    c.listMatch(),
                                    c.paymentId(),
                                    c.status(),
                                    c.riskScore(),
                                    c.holdReasons(),
                                    c.openedAt(),
                                    c.version() + 1));
                    return true;
                }
            }
            return false;
        }

        final Map<UUID, ReportDraft> drafts = new HashMap<>();

        @Override
        public void saveReportDraft(UUID caseId, ReportDraft draft) {
            drafts.put(caseId, draft);
        }

        @Override
        public Optional<ReportDraft> reportDraft(UUID caseId) {
            return Optional.ofNullable(drafts.get(caseId));
        }

        @Override
        public void saveAction(CaseAction action) {
            actions.add(action);
        }

        @Override
        public void saveApproval(Approval approval) {
            approvals.put(approval.id(), approval);
        }

        @Override
        public Optional<Approval> findApproval(UUID approvalId) {
            return Optional.ofNullable(approvals.get(approvalId));
        }

        @Override
        public boolean saveDecision(Approval decided) {
            if (!approvals.get(decided.id()).isPending()) {
                return false;
            }
            approvals.put(decided.id(), decided);
            return true;
        }

        @Override
        public List<CaseAction> actions(UUID caseId) {
            return actions.stream().filter(a -> a.caseId().equals(caseId)).toList();
        }

        @Override
        public List<Approval> approvals(UUID caseId) {
            return approvals.values().stream()
                    .filter(a -> a.caseId().equals(caseId))
                    .sorted(java.util.Comparator.comparing(Approval::requestedAt))
                    .toList();
        }

        @Override
        public List<PendingApproval> pendingApprovals() {
            return approvals.values().stream()
                    .filter(Approval::isPending)
                    .map(a -> new PendingApproval(a, find(a.caseId()).orElseThrow(), "why"))
                    .toList();
        }

        @Override
        public Page queue(Set<CaseStatus> statuses, int page, int size) {
            lastStatuses = statuses;
            var items = cases.stream()
                    .filter(c -> statuses.contains(c.status()))
                    .sorted(Comparator.comparing(ReviewCase::riskScore).reversed())
                    .toList();
            return new Page(items, page, size, items.size());
        }
    }

    private final FakeStore store = new FakeStore();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final List<Object> events = new ArrayList<>();
    private final CaseService service = new CaseService(
            store,
            meters,
            events::add,
            Clock.fixed(Instant.parse("2026-12-14T12:00:00Z"), ZoneOffset.UTC),
            new BigDecimal("0.85"));

    private UUID openCase(String risk) {
        DecisionMade hold = decision(UUID.randomUUID(), "HOLD", risk);
        service.onDecision(hold);
        return store.cases.stream()
                .filter(c -> c.decisionId().equals(Optional.of(hold.decisionId())))
                .findFirst()
                .orElseThrow()
                .id();
    }

    static DecisionMade decision(UUID decisionId, String outcome, String risk) {
        return new DecisionMade(
                decisionId,
                UUID.randomUUID(),
                outcome,
                outcome.equals("HOLD") ? List.of("SANCTIONS_MATCH") : List.of(),
                risk,
                List.of("OFAC_SDN#1"),
                "thresholds-v2",
                "none",
                "rules-v1",
                Instant.parse("2026-12-14T10:00:00Z"),
                List.of(),
                List.of());
    }

    @Test
    void hold_opensOneCase_evenWhenTheEventComesTwice() { // AC-US-13.1
        DecisionMade hold = decision(UUID.randomUUID(), "HOLD", "0.9100");

        service.onDecision(hold);
        service.onDecision(hold);

        assertThat(store.cases).singleElement().satisfies(c -> {
            assertThat(c.decisionId()).contains(hold.decisionId());
            assertThat(c.paymentId()).isEqualTo(hold.paymentId());
            assertThat(c.status()).isEqualTo(CaseStatus.OPEN);
            assertThat(c.riskScore()).isEqualByComparingTo("0.91");
            assertThat(c.holdReasons()).containsExactly("SANCTIONS_MATCH");
        });
        assertThat(meters.counter("rased.cases.opened").count()).isEqualTo(1);
    }

    @Test
    void pass_opensNoCase() {
        service.onDecision(decision(UUID.randomUUID(), "PASS", "0.1000"));

        assertThat(store.cases).isEmpty();
    }

    @Test
    void queueWithoutStatus_showsCasesThatStillNeedWork() {
        service.queue(Set.of(), 0, 50);

        assertThat(store.lastStatuses).containsExactlyInAnyOrder(CaseStatus.OPEN, CaseStatus.IN_REVIEW);
    }

    @Test
    void queue_refusesBadPaging() {
        assertThatThrownBy(() -> service.queue(Set.of(), -1, 50)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.queue(Set.of(), 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.queue(Set.of(), 0, 201)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lowRiskClear_closesTheCase_andIsPublishedForTheAudit() { // AC-US-14.2
        UUID caseId = openCase("0.7000");

        var result =
                service.act(caseId, CaseAction.Kind.CLEAR, "  Different birth year and nationality.  ", "analyst1");

        assertThat(result.status()).isEqualTo(CaseStatus.CLEARED);
        assertThat(result.approvalId()).isEmpty();
        // Opened at 10:00 (decidedAt), decided at 12:00 (the clock): two hours of review time.
        assertThat(meters.timer("rased.cases.review", "result", "CLEARED").totalTime(TimeUnit.SECONDS))
                .isEqualTo(7200);
        assertThat(store.actions).singleElement().satisfies(a -> {
            assertThat(a.comment()).isEqualTo("Different birth year and nationality.");
            assertThat(a.risky()).isFalse();
        });
        assertThat(events).singleElement().isInstanceOfSatisfying(CaseActionTaken.class, e -> {
            assertThat(e.actor()).isEqualTo("analyst1");
            assertThat(e.newStatus()).isEqualTo("CLEARED");
            assertThat(e.commentSha256())
                    .isEqualTo(CaseService.sha256("Different birth year and nationality."))
                    .hasSize(64);
        });
    }

    @Test
    void highRiskClear_waitsForASecondPerson() { // AC-US-15.1
        UUID caseId = openCase("0.8500");

        var result = service.act(caseId, CaseAction.Kind.CLEAR, "Looks like a namesake.", "analyst1");

        assertThat(result.status()).isEqualTo(CaseStatus.PENDING_APPROVAL);
        assertThat(result.approvalId()).isPresent();
        assertThat(service.pendingApprovals())
                .singleElement()
                .satisfies(p -> assertThat(p.approval().maker()).isEqualTo("analyst1"));
    }

    @Test
    void reviewTime_isCountedOnce_whenTheCaseLeavesTheQueue() {
        UUID caseId = openCase("0.9500");

        service.act(caseId, CaseAction.Kind.CLEAR, "Same name, other person.", "analyst1");

        // Waiting for a supervisor counts as decided by the analyst; the approval adds no second count.
        assertThat(meters.find("rased.cases.review").timers()).singleElement().satisfies(t -> {
            assertThat(t.getId().getTag("result")).isEqualTo("PENDING_APPROVAL");
            assertThat(t.count()).isEqualTo(1);
        });
    }

    @Test
    void makerApprovingOwnAction_isRefused_andNothingChanges() { // AC-US-15.2
        UUID caseId = openCase("0.9000");
        UUID approvalId = service.act(caseId, CaseAction.Kind.ESCALATE, "Same person.", "supervisor1")
                .approvalId()
                .orElseThrow();

        assertThatThrownBy(() -> service.decide(approvalId, Approval.Result.APPROVE, "ok", "supervisor1"))
                .isInstanceOf(Approval.FourEyesViolationException.class);
        assertThat(store.find(caseId).orElseThrow().status()).isEqualTo(CaseStatus.PENDING_APPROVAL);
        assertThat(store.approvals.get(approvalId).isPending()).isTrue();
    }

    @Test
    void anotherSupervisorApproves_andBothPeopleAreInTheEvent() { // AC-US-15.3
        UUID caseId = openCase("0.9000");
        UUID approvalId = service.act(caseId, CaseAction.Kind.ESCALATE, "Same person.", "analyst1")
                .approvalId()
                .orElseThrow();

        var result = service.decide(approvalId, Approval.Result.APPROVE, "Agreed.", "supervisor1");

        assertThat(result.status()).isEqualTo(CaseStatus.ESCALATED);
        assertThat(events).last().isInstanceOfSatisfying(ApprovalDecided.class, e -> {
            assertThat(e.maker()).isEqualTo("analyst1");
            assertThat(e.checker()).isEqualTo("supervisor1");
            assertThat(e.result()).isEqualTo("APPROVE");
        });
    }

    @Test
    void rejected_goesBackToReview_andCanBeActedOnAgain() {
        UUID caseId = openCase("0.9000");
        UUID approvalId = service.act(caseId, CaseAction.Kind.CLEAR, "Namesake.", "analyst1")
                .approvalId()
                .orElseThrow();

        assertThat(service.decide(approvalId, Approval.Result.REJECT, "Check the DOB again.", "supervisor1")
                        .status())
                .isEqualTo(CaseStatus.IN_REVIEW);
        assertThat(service.act(caseId, CaseAction.Kind.ESCALATE, "DOB matches.", "analyst1")
                        .status())
                .isEqualTo(CaseStatus.PENDING_APPROVAL);
    }

    @Test
    void noComment_isRefused() { // AC-US-14.1
        UUID caseId = openCase("0.7000");

        assertThatThrownBy(() -> service.act(caseId, CaseAction.Kind.CLEAR, "   ", "analyst1"))
                .isInstanceOf(CaseAction.MissingCommentException.class);
        assertThat(store.actions).isEmpty();
        assertThat(events).isEmpty();
    }
}
