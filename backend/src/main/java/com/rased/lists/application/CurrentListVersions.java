package com.rased.lists.application;

import com.rased.lists.api.ListsApi;
import com.rased.lists.api.PublishedListVersion;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.port.ListIndex;
import com.rased.lists.port.ListVersionStore;
import com.rased.shared.ListVersionId;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Answers {@link ListsApi}: the current versions from the database's "current" pointers, and any
 * older version for replay, rebuilding its index from PostgreSQL when Elasticsearch no longer has it.
 */
@Service
class CurrentListVersions implements ListsApi {

    private static final Logger LOG = LoggerFactory.getLogger(CurrentListVersions.class);

    private final ListVersionStore store;
    private final ListIndex index;

    CurrentListVersions(ListVersionStore store, ListIndex index) {
        this.store = store;
        this.index = index;
    }

    @Override
    public List<PublishedListVersion> currentVersions() {
        var versions = new ArrayList<PublishedListVersion>();
        for (ListSource source : ListSource.values()) {
            store.current(source)
                    .ifPresent(v -> versions.add(new PublishedListVersion(v.versionId(), index.searchIndex(v))));
        }
        return List.copyOf(versions);
    }

    @Override
    public List<PublishedListVersion> versions(List<ListVersionId> ids) {
        var versions = new ArrayList<PublishedListVersion>();
        for (ListVersionId id : ids) {
            ListVersion version =
                    store.find(id).orElseThrow(() -> new IllegalArgumentException("unknown list version " + id));
            if (!index.exists(version)) {
                long indexed = index.build(version, store.entries(version));
                LOG.info("lists.index.rebuilt version={} entries={} reason=replay", id, indexed);
                if (indexed != version.entryCount()) {
                    throw new IllegalStateException("rebuilt index of " + id + " holds " + indexed + " of "
                            + version.entryCount() + " entries");
                }
            }
            versions.add(new PublishedListVersion(id, index.searchIndex(version)));
        }
        return List.copyOf(versions);
    }
}
