package com.rased.cases.port;

import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import java.util.List;
import java.util.Set;

/** Storage of cases. */
public interface CaseStore {

    /**
     * Saves a new case unless one already exists for its decision. Returns false when it did
     * (the same event delivered twice), so each Hold gives exactly one case (AC-US-13.1).
     */
    boolean saveIfNew(ReviewCase c);

    /** One page of cases in these statuses, highest risk first, then oldest first (AC-US-13.2). */
    Page queue(Set<CaseStatus> statuses, int page, int size);

    record Page(List<ReviewCase> items, int page, int size, long total) {}
}
