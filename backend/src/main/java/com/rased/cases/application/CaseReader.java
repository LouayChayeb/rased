package com.rased.cases.application;

import com.rased.cases.api.CaseReadApi;
import com.rased.cases.api.CaseView;
import com.rased.intake.api.PaymentDetails;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.ScreeningResult;
import com.rased.shared.name.NameNormalizer;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** {@link CaseReadApi} on top of the case screen's data, with full accounts left out. */
@Service
class CaseReader implements CaseReadApi {

    private final CaseDetailService details;
    private final NameNormalizer names = new NameNormalizer();

    CaseReader(CaseDetailService details) {
        this.details = details;
    }

    @Override
    public Optional<CaseView> view(UUID caseId) {
        CaseDetailService.CaseDetail d;
        try {
            d = details.detail(caseId);
        } catch (CaseService.CaseNotFoundException e) {
            return Optional.empty();
        }
        var c = d.reviewCase();
        Optional<ScreeningResult> decision = d.decision();
        return Optional.of(new CaseView(
                c.id(),
                c.status().name(),
                c.riskScore(),
                c.holdReasons(),
                decision.map(ScreeningResult::listVersions).orElse(List.of()),
                decision.map(ScreeningResult::ruleVersion).orElse("unknown"),
                decision.map(ScreeningResult::monitoringVersion).orElse("unknown"),
                decision.map(ScreeningResult::modelVersion).orElse("unknown"),
                d.evidence().stream().map(e -> evidence(e, d.payment())).toList(),
                d.ruleHits().stream()
                        .map(h -> new CaseView.RuleHit(h.rule(), h.detail()))
                        .toList(),
                d.payment().map(CaseReader::payment)));
    }

    private CaseView.Evidence evidence(EvidenceDetails e, Optional<PaymentDetails> payment) {
        int total = payment.map(p -> "CREDITOR".equals(e.party()) ? p.creditor() : p.debtor())
                .map(p -> names.normalize(p.name()).tokens().size())
                .orElse(e.matchedTokens().size());
        return new CaseView.Evidence(
                e.party(),
                e.listVersion(),
                e.entryRef(),
                e.matchedName(),
                e.matchedTokens().size(),
                Math.max(total, e.matchedTokens().size()),
                e.matcherScores(),
                e.finalScore(),
                e.hit(),
                e.adjustments().stream()
                        .map(a -> a.kind() + " " + a.delta().toPlainString())
                        .toList());
    }

    private static CaseView.Payment payment(PaymentDetails p) {
        return new CaseView.Payment(
                p.amount(),
                p.currency(),
                p.channel(),
                p.endToEndId(),
                p.remittanceInfo(),
                party(p.debtor()),
                party(p.creditor()));
    }

    private static CaseView.Party party(PaymentDetails.Party p) {
        return new CaseView.Party(p.name(), p.accountMasked(), p.country());
    }
}
