package com.rased.lists.port;

import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListVersion;
import java.util.List;

/**
 * The search index of list entries (Elasticsearch, ADR-0007). One index per list version; a
 * per-source alias says which index screening searches (US-02, FR-LST-03).
 */
public interface ListIndex {

    /**
     * Builds the index for this version from scratch (an existing index of the same version is
     * replaced) and returns how many documents it holds afterwards.
     */
    long build(ListVersion version, List<ListEntry> entries);

    /** Points the source's "current" alias at this version's index, in one atomic step. */
    void switchCurrent(ListVersion version);

    /** Whether this version's index exists (an old one can be missing after Elasticsearch lost its disk). */
    boolean exists(ListVersion version);

    /** Name of the index that holds exactly this version, for searches pinned to a version. */
    String searchIndex(ListVersion version);
}
