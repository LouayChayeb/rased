package com.rased.audit.application;

import com.rased.assistant.api.AssistantInteracted;
import com.rased.audit.domain.AuditEntry;
import com.rased.audit.domain.NewAuditEntry;
import com.rased.audit.port.AuditStore;
import com.rased.cases.api.ApprovalDecided;
import com.rased.cases.api.CaseActionTaken;
import com.rased.screening.api.DecisionMade;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Writes events into the audit chain (FR-AUD-01). */
@Service
public class AuditLog {

    static final String SYSTEM = "system";
    /** Versions column for events that involve no list, rule or model version. */
    static final String NONE = "-";

    private final AuditStore store;
    private final JsonMapper json;

    public AuditLog(AuditStore store, JsonMapper json) {
        this.store = store;
        this.json = json;
    }

    /**
     * Records a screening decision: ids, outcome, reasons, risk, the versions it used, and which
     * list entries scored how much. No names or accounts: the payment id links to them while the
     * payment is retained (ADR-0005), and the chain stays valid after that data is deleted.
     */
    public AuditEntry decisionMade(DecisionMade e) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("decisionId", e.decisionId().toString());
        payload.put("paymentId", e.paymentId().toString());
        payload.put("outcome", e.outcome());
        payload.put("holdReasons", e.holdReasons());
        payload.put("riskScore", e.riskScore());
        payload.put("evidence", e.evidence().stream().map(AuditLog::evidence).toList());
        return store.append(new NewAuditEntry(
                "DECISION_MADE",
                SYSTEM,
                e.decidedAt(),
                String.join(",", e.listVersions()),
                e.ruleVersion(),
                e.modelVersion(),
                json.writeValueAsString(payload)));
    }

    /** Records a clear or escalate by a person (AC-US-14.2). */
    public AuditEntry caseAction(CaseActionTaken e) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("caseId", e.caseId().toString());
        payload.put("paymentId", e.paymentId().toString());
        payload.put("actionId", e.actionId().toString());
        payload.put("action", e.action());
        payload.put("risky", e.risky());
        payload.put("newStatus", e.newStatus());
        payload.put("commentSha256", e.commentSha256());
        return store.append(new NewAuditEntry(
                "CASE_" + e.action(), e.actor(), e.at(), NONE, NONE, NONE, json.writeValueAsString(payload)));
    }

    /**
     * Records an assistant answer (FR-AUD-04, AC-US-20.4): the prompt's and answer's SHA-256, the
     * corpus sections used and the model version. The full text is in {@code
     * assistant_interaction}; these hashes prove it hasn't changed since.
     */
    public AuditEntry assistantInteraction(AssistantInteracted e) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("interactionId", e.interactionId().toString());
        payload.put("caseId", e.caseId().toString());
        payload.put("task", e.task());
        payload.put("promptSha256", e.promptSha256());
        payload.put("sources", e.sourceRefs());
        payload.put("answerSha256", e.answerSha256());
        payload.put("dontKnow", e.dontKnow());
        payload.put("injectionFlagged", e.injectionFlagged());
        payload.put("tokensUsed", e.tokensUsed());
        return store.append(new NewAuditEntry(
                "ASSISTANT_INTERACTION",
                e.actor(),
                e.at(),
                NONE,
                NONE,
                e.modelVersion(),
                json.writeValueAsString(payload)));
    }

    /** Records a four-eyes decision, naming both the maker and the checker (AC-US-15.3). */
    public AuditEntry approvalDecided(ApprovalDecided e) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("approvalId", e.approvalId().toString());
        payload.put("caseId", e.caseId().toString());
        payload.put("paymentId", e.paymentId().toString());
        payload.put("proposed", e.proposed());
        payload.put("maker", e.maker());
        payload.put("checker", e.checker());
        payload.put("result", e.result());
        payload.put("newStatus", e.newStatus());
        payload.put("commentSha256", e.commentSha256());
        return store.append(new NewAuditEntry(
                "APPROVAL_" + e.result(), e.checker(), e.at(), NONE, NONE, NONE, json.writeValueAsString(payload)));
    }

    private static Map<String, Object> evidence(DecisionMade.EvidenceItem i) {
        var m = new LinkedHashMap<String, Object>();
        m.put("party", i.party());
        m.put("listVersion", i.listVersion());
        m.put("entryRef", i.entryRef());
        m.put("finalScore", i.finalScore());
        m.put("hit", i.hit());
        return m;
    }
}
