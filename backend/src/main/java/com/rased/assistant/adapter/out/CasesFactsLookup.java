package com.rased.assistant.adapter.out;

import com.rased.assistant.domain.CaseFacts;
import com.rased.assistant.port.CaseFactsLookup;
import com.rased.cases.api.CaseReadApi;
import com.rased.cases.api.CaseView;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/** The cases module's read API, turned into the assistant's {@link CaseFacts}. */
public class CasesFactsLookup implements CaseFactsLookup {

    private final CaseReadApi cases;

    public CasesFactsLookup(CaseReadApi cases) {
        this.cases = cases;
    }

    @Override
    public Optional<CaseFacts> find(UUID caseId) {
        return cases.view(caseId).map(CasesFactsLookup::facts);
    }

    static CaseFacts facts(CaseView v) {
        String versions = "lists " + (v.listVersions().isEmpty() ? "none" : String.join(", ", v.listVersions()))
                + "; thresholds " + v.ruleVersion() + "; rules " + v.monitoringVersion() + "; anomaly model "
                + v.modelVersion();
        return new CaseFacts(
                v.caseId(),
                v.status(),
                v.riskScore(),
                v.holdReasons(),
                versions,
                v.evidence().stream()
                        .map(e -> new CaseFacts.NameEvidence(
                                e.party(),
                                e.listVersion(),
                                e.entryRef(),
                                e.matchedName(),
                                e.tokensMatched(),
                                e.tokensTotal(),
                                scores(e.matcherScores()),
                                e.finalScore(),
                                e.hit(),
                                e.adjustments()))
                        .toList(),
                v.ruleHits().stream()
                        .map(h -> new CaseFacts.RuleHit(h.rule(), h.detail()))
                        .toList(),
                v.payment()
                        .map(p -> new CaseFacts.Payment(
                                p.amount(),
                                p.currency(),
                                p.channel(),
                                p.endToEndId(),
                                p.message(),
                                party(p.debtor()),
                                party(p.creditor()))));
    }

    /** {@code JARO_WINKLER 0.95, PHONETIC 1.0}, sorted by name. */
    private static String scores(Map<String, BigDecimal> scores) {
        return new TreeMap<>(scores)
                .entrySet().stream()
                        .map(e -> e.getKey() + " " + e.getValue().toPlainString())
                        .collect(Collectors.joining(", "));
    }

    private static CaseFacts.Party party(CaseView.Party p) {
        return new CaseFacts.Party(p.name(), p.accountMasked(), p.country());
    }
}
