package com.rased.lists.api;

import com.rased.shared.ListVersionId;
import java.util.Objects;

/**
 * A list version that is in use, and the search index that holds its entries.
 *
 * @param id e.g. {@code OFAC_SDN#3}
 * @param searchIndex the Elasticsearch index of exactly this version
 */
public record PublishedListVersion(ListVersionId id, String searchIndex) {

    public PublishedListVersion {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(searchIndex, "searchIndex");
    }
}
