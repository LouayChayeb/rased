package com.rased.cases.adapter.in;

import com.rased.cases.application.CaseDetailService.CaseDetail;
import com.rased.cases.application.CaseDetailService.NamedParty;
import com.rased.cases.domain.Approval;
import com.rased.cases.domain.CaseAction;
import com.rased.intake.api.PaymentDetails;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.ScreeningResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Body of {@code GET /api/v1/cases/{caseId}}, the only answer with full account numbers
 * (FR-CAS-07): the analyst needs them to check the payment. Scores and amounts are strings so no client turns
 * them into floating point. Parts that are missing (a payment removed by retention) are null.
 */
record CaseDetailResponse(
        UUID caseId,
        UUID paymentId,
        UUID decisionId,
        ListMatch listMatch,
        String status,
        String riskScore,
        List<String> holdReasons,
        Instant openedAt,
        Payment payment,
        Decision decision,
        List<Evidence> evidence,
        List<RuleHit> ruleHits,
        List<Action> actions,
        List<ApprovalView> approvals) {

    /** A behaviour rule that fired (US-18), e.g. STRUCTURING with what was seen. */
    record RuleHit(String rule, String detail) {}

    /** For a list-update case (US-03): which new list entry the counterparty matches. */
    record ListMatch(String listVersion, String entryRef, String party) {}

    record Party(
            String name,
            String nameLatin,
            String accountMasked,
            String account,
            String country,
            Integer birthYear,
            String nationality) {

        static Party of(NamedParty p) {
            PaymentDetails.Party party = p.party();
            return new Party(
                    party.name(),
                    p.nameLatin(),
                    party.accountMasked(),
                    party.account().orElse(null),
                    party.country(),
                    party.birthYear().orElse(null),
                    party.nationality().orElse(null));
        }
    }

    record Payment(
            String endToEndId,
            String amount,
            String currency,
            String channel,
            String remittanceInfo,
            Instant receivedAt,
            Party debtor,
            Party creditor) {}

    record Decision(
            String outcome,
            Instant decidedAt,
            List<String> listVersions,
            String ruleVersion,
            String modelVersion,
            String monitoringVersion) {

        static Decision of(ScreeningResult r) {
            return new Decision(
                    r.outcome().name(),
                    r.decidedAt(),
                    r.listVersions(),
                    r.ruleVersion(),
                    r.modelVersion(),
                    r.monitoringVersion());
        }
    }

    record Adjustment(String kind, String delta, String detail) {}

    record Evidence(
            String party,
            String listVersion,
            String entryRef,
            String matchedName,
            List<String> matchedTokens,
            Map<String, String> matcherScores,
            String nameScore,
            List<Adjustment> adjustments,
            String finalScore,
            boolean hit) {

        static Evidence of(EvidenceDetails e) {
            var scores = new TreeMap<String, String>();
            e.matcherScores().forEach((k, v) -> scores.put(k, plain(v)));
            return new Evidence(
                    e.party(),
                    e.listVersion(),
                    e.entryRef(),
                    e.matchedName(),
                    e.matchedTokens(),
                    scores,
                    plain(e.nameScore()),
                    e.adjustments().stream()
                            .map(a -> new Adjustment(a.kind(), plain(a.delta()), a.detail()))
                            .toList(),
                    plain(e.finalScore()),
                    e.hit());
        }
    }

    record Action(UUID actionId, String action, String actor, String comment, boolean risky, Instant at) {

        static Action of(CaseAction a) {
            return new Action(a.id(), a.kind().name(), a.actor(), a.comment(), a.risky(), a.at());
        }
    }

    record ApprovalView(
            UUID approvalId,
            String proposed,
            String maker,
            Instant requestedAt,
            String checker,
            String result,
            String comment,
            Instant decidedAt) {

        static ApprovalView of(Approval a) {
            var d = a.decision();
            return new ApprovalView(
                    a.id(),
                    a.proposed().name(),
                    a.maker(),
                    a.requestedAt(),
                    d.map(Approval.Decision::checker).orElse(null),
                    d.map(x -> x.result().name()).orElse(null),
                    d.map(Approval.Decision::comment).orElse(null),
                    d.map(Approval.Decision::at).orElse(null));
        }
    }

    static CaseDetailResponse of(CaseDetail d) {
        var c = d.reviewCase();
        Payment payment = d.payment()
                .map(p -> new Payment(
                        p.endToEndId(),
                        plain(p.amount()),
                        p.currency(),
                        p.channel(),
                        p.remittanceInfo().orElse(null),
                        p.receivedAt(),
                        d.debtor().map(Party::of).orElse(null),
                        d.creditor().map(Party::of).orElse(null)))
                .orElse(null);
        return new CaseDetailResponse(
                c.id(),
                c.paymentId(),
                c.decisionId().orElse(null),
                c.listMatch()
                        .map(m -> new ListMatch(m.listVersion(), m.entryRef(), m.party()))
                        .orElse(null),
                c.status().name(),
                c.riskScore().toPlainString(),
                c.holdReasons(),
                c.openedAt(),
                payment,
                d.decision().map(Decision::of).orElse(null),
                d.evidence().stream().map(Evidence::of).toList(),
                d.ruleHits().stream()
                        .map(r -> new RuleHit(r.rule(), r.detail()))
                        .toList(),
                d.actions().stream().map(Action::of).toList(),
                d.approvals().stream().map(ApprovalView::of).toList());
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
