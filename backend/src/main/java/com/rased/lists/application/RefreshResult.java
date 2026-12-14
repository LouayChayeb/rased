package com.rased.lists.application;

import com.rased.lists.domain.ListSource;
import com.rased.shared.ListVersionId;

/** Outcome of one list refresh. A sealed type: callers must handle all three cases. */
public sealed interface RefreshResult {

    ListSource source();

    /** A version was stored (or a stored one finished indexing) and is now current. */
    record Created(ListSource source, ListVersionId versionId, int entryCount) implements RefreshResult {}

    /** Same checksum as the latest version: nothing stored (AC-US-01.2). */
    record Unchanged(ListSource source, ListVersionId latest) implements RefreshResult {}

    /** Download or parsing failed: the previous version stays current (AC-US-01.3). */
    record Failed(ListSource source, String reason) implements RefreshResult {}
}
