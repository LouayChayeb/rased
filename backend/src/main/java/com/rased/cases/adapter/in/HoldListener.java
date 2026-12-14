package com.rased.cases.adapter.in;

import com.rased.cases.application.CaseService;
import com.rased.screening.api.DecisionMade;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Turns held payments into cases. Runs after the decision is committed, in its own transaction;
 * Spring Modulith keeps the event until this succeeds and re-sends it after a restart, so no Hold
 * is left without a case.
 */
@Component
class HoldListener {

    private final CaseService cases;

    HoldListener(CaseService cases) {
        this.cases = cases;
    }

    @ApplicationModuleListener
    void on(DecisionMade decision) {
        cases.onDecision(decision);
    }
}
