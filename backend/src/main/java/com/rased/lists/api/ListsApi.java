package com.rased.lists.api;

import com.rased.shared.ListVersionId;
import java.util.List;

/** Read access to the list versions screening must use (FR-LST, ADR-0006). */
public interface ListsApi {

    /**
     * The current version of every list source that has one, with the search index that holds
     * exactly that version. Searching that index, not the moving "current" alias, means a decision
     * records the versions it really used, even if a refresh switches the alias meanwhile. Empty
     * before the first list is published.
     */
    List<PublishedListVersion> currentVersions();

    /**
     * These exact versions, current or not, for replaying an old decision (US-25, AC-US-25.2). An
     * index that no longer exists is rebuilt from the entries stored in PostgreSQL first.
     *
     * @throws IllegalArgumentException if one of the versions was never stored
     */
    List<PublishedListVersion> versions(List<ListVersionId> ids);
}
