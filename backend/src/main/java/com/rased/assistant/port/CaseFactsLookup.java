package com.rased.assistant.port;

import com.rased.assistant.domain.CaseFacts;
import java.util.Optional;
import java.util.UUID;

/** Reads one case for the assistant; read-only by design (FR-AST-04). */
public interface CaseFactsLookup {

    Optional<CaseFacts> find(UUID caseId);
}
