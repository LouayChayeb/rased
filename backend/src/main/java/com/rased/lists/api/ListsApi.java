package com.rased.lists.api;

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
}
