package com.rased.cases.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Reading cases from another module. There is deliberately no method that changes a case: the
 * assistant depends on this interface only, and an architecture test keeps it that way
 * (FR-AST-04, AC-US-22.1).
 */
public interface CaseReadApi {

    /** @return empty if no case has this id */
    Optional<CaseView> view(UUID caseId);
}
