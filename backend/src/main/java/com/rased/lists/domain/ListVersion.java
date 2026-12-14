package com.rased.lists.domain;

import com.rased.shared.ListVersionId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One stored, immutable download of a list (FR-LST-02). Never updated after it is saved; a changed
 * file becomes a new version with the next sequence number.
 */
public record ListVersion(
        UUID id, ListVersionId versionId, Checksum checksum, String sourceUrl, Instant downloadedAt, int entryCount) {

    public ListVersion {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(versionId, "versionId");
        Objects.requireNonNull(checksum, "checksum");
        Objects.requireNonNull(sourceUrl, "sourceUrl");
        Objects.requireNonNull(downloadedAt, "downloadedAt");
        if (entryCount < 1) {
            throw new IllegalArgumentException("a list version needs at least one entry");
        }
    }

    public ListSource source() {
        return ListSource.valueOf(versionId.source());
    }
}
