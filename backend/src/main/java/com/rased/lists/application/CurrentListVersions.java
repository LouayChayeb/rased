package com.rased.lists.application;

import com.rased.lists.api.ListsApi;
import com.rased.lists.api.PublishedListVersion;
import com.rased.lists.domain.ListSource;
import com.rased.lists.port.ListIndex;
import com.rased.lists.port.ListVersionStore;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Answers {@link ListsApi#currentVersions()} from the database's "current" pointers. */
@Service
class CurrentListVersions implements ListsApi {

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
}
