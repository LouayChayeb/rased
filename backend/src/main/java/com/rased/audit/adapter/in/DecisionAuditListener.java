package com.rased.audit.adapter.in;

import com.rased.audit.application.AuditLog;
import com.rased.screening.api.DecisionMade;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Writes every stored decision into the audit chain (FR-AUD-01).
 *
 * <p>{@link ApplicationModuleListener} runs after the decision's transaction has committed, in its
 * own transaction and thread, so a slow audit write never slows a payment answer. The event was
 * saved by Spring Modulith together with the decision; it is marked done only when this listener
 * succeeds, and re-sent after a restart if not. So no decision is left out of the audit log.
 */
@Component
class DecisionAuditListener {

    private final AuditLog audit;

    DecisionAuditListener(AuditLog audit) {
        this.audit = audit;
    }

    @ApplicationModuleListener
    void on(DecisionMade event) {
        audit.decisionMade(event);
    }
}
