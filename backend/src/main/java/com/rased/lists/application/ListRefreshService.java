package com.rased.lists.application;

import com.rased.lists.api.ListVersionPublished;
import com.rased.lists.api.ListVersionPublished.AddedEntry;
import com.rased.lists.domain.Checksum;
import com.rased.lists.domain.ListDiff;
import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListParser;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.port.ListFileFetcher;
import com.rased.lists.port.ListIndex;
import com.rased.lists.port.ListVersionStore;
import com.rased.shared.ListVersionId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Downloads a list, stores it as a new immutable version only if its SHA-256 changed, indexes it,
 * and only then makes it current (US-01, US-02, FR-LST-01..03).
 *
 * <p>Order matters: store → build index → check count → switch alias → switch database pointer.
 * If indexing fails, the version stays stored but not current, and screening keeps using the
 * previous version (AC-US-02.2). The next refresh sees an identical file whose version is not
 * current, and retries the indexing from the stored raw file.
 *
 * <p>Any failure is caught, logged as {@code ERROR} and counted in {@code
 * rased_list_refresh_failures_total}, which the operational alert watches (AC-US-01.3).
 */
@Service
public class ListRefreshService {

    private static final Logger LOG = LoggerFactory.getLogger(ListRefreshService.class);

    private final ListFileFetcher fetcher;
    private final ListVersionStore store;
    private final ListIndex index;
    private final Map<ListSource, ListParser> parsers = new EnumMap<>(ListSource.class);
    private final Clock clock;
    private final MeterRegistry meters;
    private final ApplicationEventPublisher events;
    private final TransactionOperations tx;

    public ListRefreshService(
            ListFileFetcher fetcher,
            ListVersionStore store,
            ListIndex index,
            List<ListParser> parsers,
            Clock clock,
            MeterRegistry meters,
            ApplicationEventPublisher events,
            TransactionOperations tx) {
        this.fetcher = fetcher;
        this.store = store;
        this.index = index;
        this.clock = clock;
        this.meters = meters;
        this.events = events;
        this.tx = tx;
        parsers.forEach(p -> this.parsers.put(p.source(), p));
    }

    /** Refreshes every source; one failing source does not stop the others. */
    public List<RefreshResult> refreshAll() {
        return parsers.keySet().stream().map(this::refresh).toList();
    }

    /** Not one big transaction on purpose: the download is slow network I/O. Each store call is atomic. */
    public RefreshResult refresh(ListSource source) {
        try {
            var file = fetcher.fetch(source);
            var checksum = Checksum.of(file.content());
            Optional<ListVersion> latest = store.latest(source);

            if (latest.isPresent() && latest.get().checksum().equals(checksum)) {
                ListVersion stored = latest.get();
                if (isCurrent(stored)) {
                    LOG.info("list.refresh.unchanged source={} version={}", source, stored.versionId());
                    return new RefreshResult.Unchanged(source, stored.versionId());
                }
                LOG.info("list.refresh.resume source={} version={}", source, stored.versionId());
                return publish(stored, parserFor(source).parse(store.rawFile(stored)));
            }

            List<ListEntry> entries = parserFor(source).parse(file.content());
            long sequence = latest.map(v -> v.versionId().sequence() + 1).orElse(1L);
            var version = new ListVersion(
                    UUID.randomUUID(),
                    new ListVersionId(source.name(), sequence),
                    checksum,
                    file.sourceUrl(),
                    clock.instant(),
                    entries.size());
            store.save(version, file.content(), entries);
            return publish(version, entries);
        } catch (RuntimeException e) {
            failures(source).increment();
            LOG.error("list.refresh.failed source={} reason={}", source, e.toString());
            return new RefreshResult.Failed(source, e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private RefreshResult publish(ListVersion version, List<ListEntry> entries) {
        long indexed = index.build(version, entries);
        if (indexed != entries.size()) { // AC-US-02.1
            throw new IllegalStateException(
                    "index of " + version.versionId() + " holds " + indexed + " entries, expected " + entries.size());
        }
        Optional<ListVersion> previous = store.current(version.source()).filter(c -> !c.id().equals(version.id()));
        List<AddedEntry> added = previous.map(
                        p -> ListDiff.added(parserFor(version.source()).parse(store.rawFile(p)), entries))
                .orElse(List.of());
        index.switchCurrent(version);
        // The pointer and the event in one transaction: re-screening (US-03) happens exactly when,
        // and only if, the version really became current. Spring Modulith keeps the event until
        // its listener has finished, even across a restart.
        tx.executeWithoutResult(s -> {
            store.makeCurrent(version);
            events.publishEvent(
                    new ListVersionPublished(version.versionId(), previous.map(ListVersion::versionId), added));
        });
        LOG.info(
                "list.version.published source={} version={} entries={} addedOrRenamed={}",
                version.source(),
                version.versionId(),
                indexed,
                added.size());
        return new RefreshResult.Created(version.source(), version.versionId(), entries.size());
    }

    private boolean isCurrent(ListVersion version) {
        return store.current(version.source())
                .map(c -> c.id().equals(version.id()))
                .orElse(false);
    }

    private ListParser parserFor(ListSource source) {
        ListParser parser = parsers.get(source);
        if (parser == null) {
            throw new IllegalStateException("no parser for " + source);
        }
        return parser;
    }

    private Counter failures(ListSource source) {
        return Counter.builder("rased.list.refresh.failures")
                .description("List refreshes that failed; the previous version stayed current")
                .tag("source", source.name())
                .register(meters);
    }
}
