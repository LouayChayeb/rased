package com.rased.lists.port;

import java.time.Instant;

/**
 * One row of the list-versions screen (US-04, FR-LST-05).
 *
 * @param versionId e.g. {@code OFAC_SDN#3}
 * @param added entries in this version whose list reference was not in the previous version
 * @param removed entries of the previous version that are gone in this one
 * @param current true if screening uses this version now
 */
public record ListVersionSummary(
        String versionId,
        String source,
        long sequence,
        Instant downloadedAt,
        String checksumSha256,
        String sourceUrl,
        int entryCount,
        int added,
        int removed,
        boolean current) {}
