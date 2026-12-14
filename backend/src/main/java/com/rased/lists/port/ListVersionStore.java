package com.rased.lists.port;

import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import java.util.List;
import java.util.Optional;

/** Persistence of list versions, their raw files and parsed entries. */
public interface ListVersionStore {

    /** Highest sequence stored for this source, whether or not it is current. */
    Optional<ListVersion> latest(ListSource source);

    /** The version screening uses now for this source. */
    Optional<ListVersion> current(ListSource source);

    /** Stores version, raw file and entries in one transaction: either everything is saved or nothing is. */
    void save(ListVersion version, byte[] rawFile, List<ListEntry> entries);

    /** The file as downloaded for this version. */
    byte[] rawFile(ListVersion version);

    /** Points "current" for the version's source at this version. */
    void makeCurrent(ListVersion version);

    /** All versions, newest first. */
    List<ListVersion> all();

    /** All versions with their changes against the previous version of the same source, newest first. */
    List<ListVersionSummary> summaries();
}
