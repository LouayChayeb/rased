package com.rased.audit.adapter.in;

import com.rased.assistant.api.AssistantInteracted;
import com.rased.audit.application.AuditLog;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Writes every assistant answer into the audit chain (FR-AUD-04, AC-US-20.4). Same guarantees as
 * {@link DecisionAuditListener}: after commit, retried after a restart.
 */
@Component
class AssistantAuditListener {

    private final AuditLog audit;

    AssistantAuditListener(AuditLog audit) {
        this.audit = audit;
    }

    @ApplicationModuleListener
    void on(AssistantInteracted event) {
        audit.assistantInteraction(event);
    }
}
