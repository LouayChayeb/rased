package com.rased.screening.port;

import com.rased.lists.api.PublishedListVersion;
import com.rased.screening.domain.Candidate;
import com.rased.shared.name.NormalizedName;
import java.util.List;

/**
 * Finds list entries that might be the same person as a name (ADR-0007). It casts a wide net on
 * purpose (fuzzy and spelling-key search); {@code MatchScorer} then decides what is a hit.
 */
public interface CandidateSearch {

    /** Up to {@code limit} candidates from exactly these list versions, most relevant first. */
    List<Candidate> search(NormalizedName name, List<PublishedListVersion> versions, int limit);

    /**
     * Runs a few throw-away searches once at startup, so the first real payments don't pay for
     * cold caches and connections. Never throws; does nothing by default.
     */
    default void warmUp(List<PublishedListVersion> versions) {}
}
