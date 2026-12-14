package com.rased.audit.application;

import com.rased.audit.domain.AuditEntry;
import com.rased.audit.domain.NewAuditEntry;
import com.rased.audit.port.AuditStore;
import com.rased.screening.api.DecisionMade;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Writes events into the audit chain (FR-AUD-01). */
@Service
public class AuditLog {

    static final String SYSTEM = "system";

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
