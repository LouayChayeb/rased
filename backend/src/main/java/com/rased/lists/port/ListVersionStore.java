package com.rased.lists.port;

import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.shared.ListVersionId;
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

    /** One version by its id, current or not (for replay, US-25). */
    Optional<ListVersion> find(ListVersionId id);

    /** The parsed entries of this version, as stored when it was downloaded. */
    List<ListEntry> entries(ListVersion version);

    /** The file as downloaded for this version. */
    byte[] rawFile(ListVersion version);

    /** Points "current" for the version's source at this version. */
    void makeCurrent(ListVersion version);

    /** All versions, newest first. */
    List<ListVersion> all();

    /** All versions with their changes against the previous version of the same source, newest first. */
    List<ListVersionSummary> summaries();

    /**
     * One page of a version's entries, by primary name, optionally only those whose primary name
     * or an alias contains the text (any case). Empty when the version does not exist.
     */
    Optional<EntryPage> searchEntries(ListVersionId id, Optional<String> text, int page, int size);

    /** An entry as the lists screen shows it. */
    record EntryRow(
            String sourceRef,
            String entityType,
            String primaryName,
            List<String> aliases,
            Integer birthYear,
            List<String> nationalities) {}

    record EntryPage(List<EntryRow> items, int page, int size, long total) {}
}
