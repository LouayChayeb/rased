package com.rased.cases.application;

import com.rased.cases.domain.Approval;
import com.rased.cases.domain.CaseAction;
import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import com.rased.intake.api.PaymentDetails;
import com.rased.intake.api.PaymentLookup;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.RuleHitDetails;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningResult;
import com.rased.shared.name.NameNormalizer;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Everything an analyst needs on one screen (US-16, FR-CAS-05): the case, the payment as it was
 * received, each party's name as written and in Latin letters, the decision's versions and
 * evidence, and the case's history. It only reads; the payment and the decision come from the
 * intake and screening modules through their published APIs, never from their tables.
 */
@Service
public class CaseDetailService {

    private final CaseStore store;
    private final PaymentLookup payments;
    private final ScreeningApi screening;
    private final NameNormalizer names = new NameNormalizer();

    public CaseDetailService(CaseStore store, PaymentLookup payments, ScreeningApi screening) {
        this.store = store;
        this.payments = payments;
        this.screening = screening;
    }

    /** @throws CaseService.CaseNotFoundException no case has this id */
    public CaseDetail detail(UUID caseId) {
        ReviewCase c = store.find(caseId).orElseThrow(() -> new CaseService.CaseNotFoundException(caseId));
        Optional<PaymentDetails> payment = payments.find(c.paymentId());
        return new CaseDetail(
                c,
                payment.map(p -> party(p.debtor())),
                payment.map(p -> party(p.creditor())),
                payment,
                screening.decisionFor(c.paymentId()),
                screening.evidenceFor(c.paymentId()),
                screening.ruleHitsFor(c.paymentId()),
                store.actions(caseId),
                store.approvals(caseId));
    }

    private NamedParty party(PaymentDetails.Party p) {
        return new NamedParty(p, names.latin(p.name()));
    }

    /**
     * A payment party with its name in Latin letters next to the name as written.
     *
     * @param party as received
     * @param nameLatin machine transliteration for reading, not for matching
     */
    public record NamedParty(PaymentDetails.Party party, String nameLatin) {}

    /**
     * The case screen's content. The payment and the decision are optional only to keep the
     * screen usable if a module's data is missing (e.g. retention removed the payment).
     */
    public record CaseDetail(
            ReviewCase reviewCase,
            Optional<NamedParty> debtor,
            Optional<NamedParty> creditor,
            Optional<PaymentDetails> payment,
            Optional<ScreeningResult> decision,
            List<EvidenceDetails> evidence,
            List<RuleHitDetails> ruleHits,
            List<CaseAction> actions,
            List<Approval> approvals) {}
}
