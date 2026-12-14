package com.rased.lists.application;

import com.rased.lists.domain.Checksum;
import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListParser;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.port.ListFileFetcher;
import com.rased.lists.port.ListVersionStore;
import com.rased.shared.ListVersionId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Downloads a list, and stores it as a new immutable version only if its SHA-256 changed
 * (US-01, FR-LST-01, FR-LST-02).
 *
 * <p>Failure handling (AC-US-01.3): any download or parsing error is caught, logged as an
 * {@code ERROR} and counted in the metric {@code rased_list_refresh_failures_total}, which the
 * operational alert watches. Nothing is stored, so the previous version stays current.
 */
@Service
public class ListRefreshService {

    private static final Logger LOG = LoggerFactory.getLogger(ListRefreshService.class);

    private final ListFileFetcher fetcher;
    private final ListVersionStore store;
    private final Map<ListSource, ListParser> parsers = new EnumMap<>(ListSource.class);
    private final Clock clock;
    private final MeterRegistry meters;

    public ListRefreshService(
            ListFileFetcher fetcher,
            ListVersionStore store,
            List<ListParser> parsers,
            Clock clock,
            MeterRegistry meters) {
        this.fetcher = fetcher;
        this.store = store;
        this.clock = clock;
        this.meters = meters;
        parsers.forEach(p -> this.parsers.put(p.source(), p));
    }

    /** Refreshes every source; one failing source does not stop the others. */
    public List<RefreshResult> refreshAll() {
        return parsers.keySet().stream().map(this::refresh).toList();
    }

    /** Not one big transaction on purpose: the download is slow network I/O. The store's save is atomic. */
    public RefreshResult refresh(ListSource source) {
        try {
            var file = fetcher.fetch(source);
            var checksum = Checksum.of(file.content());
            var latest = store.latest(source);

            if (latest.isPresent() && latest.get().checksum().equals(checksum)) {
                LOG.info(
                        "list.refresh.unchanged source={} version={}",
                        source,
                        latest.get().versionId());
                return new RefreshResult.Unchanged(source, latest.get().versionId());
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

            // Week 1: current as soon as stored. US-02 moves the switch after a successful index build.
            store.saveAsCurrent(version, file.content(), entries);

            LOG.info(
                    "list.version.published source={} version={} entries={}",
                    source,
                    version.versionId(),
                    entries.size());
            return new RefreshResult.Created(source, version.versionId(), entries.size());
        } catch (RuntimeException e) {
            failures(source).increment();
            LOG.error("list.refresh.failed source={} reason={}", source, e.toString());
            return new RefreshResult.Failed(source, e.getMessage() == null ? e.toString() : e.getMessage());
        }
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
                .description("List downloads or parses that failed; the previous version stayed current")
                .tag("source", source.name())
                .register(meters);
    }
}
