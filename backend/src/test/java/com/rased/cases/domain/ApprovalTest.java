package com.rased.cases.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ApprovalTest {

    private static final BigDecimal HIGH = new BigDecimal("0.85");

    private static ReviewCase openCase(String risk) {
        return ReviewCase.open(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                new BigDecimal(risk),
                List.of("SANCTIONS_MATCH"),
                Instant.EPOCH);
    }

    private static ReviewCase.Outcome act(ReviewCase c, CaseAction.Kind kind) {
        return c.act(kind, "analyst1", "reason", HIGH, UUID.randomUUID(), UUID.randomUUID(), Instant.EPOCH);
    }

    @Test
    void clearBelowThreshold_closesAtOnce() {
        ReviewCase.Outcome o = act(openCase("0.8499"), CaseAction.Kind.CLEAR);

        assertThat(o.updated().status()).isEqualTo(CaseStatus.CLEARED);
        assertThat(o.action().risky()).isFalse();
        assertThat(o.approval()).isEmpty();
    }

    @Test
    void clearAtThreshold_andAnyEscalation_areRisky() {
        assertThat(act(openCase("0.8500"), CaseAction.Kind.CLEAR).updated().status())
                .isEqualTo(CaseStatus.PENDING_APPROVAL);
        ReviewCase.Outcome escalate = act(openCase("0.1000"), CaseAction.Kind.ESCALATE);
        assertThat(escalate.updated().status()).isEqualTo(CaseStatus.PENDING_APPROVAL);
        assertThat(escalate.approval()).hasValueSatisfying(a -> {
            assertThat(a.maker()).isEqualTo("analyst1");
            assertThat(a.proposed()).isEqualTo(CaseAction.Kind.ESCALATE);
            assertThat(a.isPending()).isTrue();
        });
    }

    @Test
    void makerCannotDecideTheirOwnAction() {
        Approval a = act(openCase("0.9"), CaseAction.Kind.ESCALATE).approval().orElseThrow();

        assertThatThrownBy(() -> a.decide("analyst1", Approval.Result.APPROVE, "ok", Instant.EPOCH))
                .isInstanceOf(Approval.FourEyesViolationException.class);
        assertThatThrownBy(() -> a.decide("analyst1", Approval.Result.REJECT, "no", Instant.EPOCH))
                .isInstanceOf(Approval.FourEyesViolationException.class);
    }

    @Test
    void approvalIsDecidedOnce_andNeedsAComment() {
        Approval a = act(openCase("0.9"), CaseAction.Kind.ESCALATE).approval().orElseThrow();

        assertThatThrownBy(() -> a.decide("supervisor1", Approval.Result.APPROVE, " ", Instant.EPOCH))
                .isInstanceOf(CaseAction.MissingCommentException.class);
        Approval decided = a.decide("supervisor1", Approval.Result.APPROVE, "ok", Instant.EPOCH);
        assertThatThrownBy(() -> decided.decide("supervisor2", Approval.Result.REJECT, "no", Instant.EPOCH))
                .isInstanceOf(InvalidTransitionException.class);
    }

    @Test
    void approvedClear_closes_approvedEscalation_escalates_rejection_reopens() {
        ReviewCase.Outcome clear = act(openCase("0.9"), CaseAction.Kind.CLEAR);
        ReviewCase.Outcome escalate = act(openCase("0.9"), CaseAction.Kind.ESCALATE);

        assertThat(clear.updated()
                        .afterApproval(clear.approval()
                                .orElseThrow()
                                .decide("s1", Approval.Result.APPROVE, "ok", Instant.EPOCH))
                        .status())
                .isEqualTo(CaseStatus.CLEARED);
        assertThat(escalate.updated()
                        .afterApproval(escalate.approval()
                                .orElseThrow()
                                .decide("s1", Approval.Result.APPROVE, "ok", Instant.EPOCH))
                        .status())
                .isEqualTo(CaseStatus.ESCALATED);
        assertThat(clear.updated()
                        .afterApproval(clear.approval()
                                .orElseThrow()
                                .decide("s1", Approval.Result.REJECT, "no", Instant.EPOCH))
                        .status())
                .isEqualTo(CaseStatus.IN_REVIEW);
    }

    @Test
    void closedOrPendingCase_cannotBeActedOn() {
        ReviewCase cleared = act(openCase("0.5"), CaseAction.Kind.CLEAR).updated();
        ReviewCase pending = act(openCase("0.9"), CaseAction.Kind.CLEAR).updated();

        assertThatThrownBy(() -> act(cleared, CaseAction.Kind.ESCALATE)).isInstanceOf(InvalidTransitionException.class);
        assertThatThrownBy(() -> act(pending, CaseAction.Kind.CLEAR)).isInstanceOf(InvalidTransitionException.class);
    }
}
