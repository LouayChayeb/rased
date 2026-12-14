package com.rased.audit.adapter.in;

import com.rased.audit.application.AuditLog;
import com.rased.cases.api.ApprovalDecided;
import com.rased.cases.api.CaseActionTaken;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Writes every case action and four-eyes decision into the audit chain (AC-US-14.2, AC-US-15.3).
 * Same guarantees as {@link DecisionAuditListener}: after commit, retried after a restart.
 */
@Component
class CaseAuditListener {

    private final AuditLog audit;

    CaseAuditListener(AuditLog audit) {
        this.audit = audit;
    }

    @ApplicationModuleListener
    void on(CaseActionTaken event) {
        audit.caseAction(event);
    }

    @ApplicationModuleListener
    void on(ApprovalDecided event) {
        audit.approvalDecided(event);
    }
}
