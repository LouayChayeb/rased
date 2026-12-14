package com.rased.lists.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.domain.OfacSdnParser;
import com.rased.lists.domain.Samples;
import com.rased.lists.port.ListFileFetcher;
import com.rased.lists.port.ListVersionStore;
import com.rased.shared.ListVersionId;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** TC-01 at unit level: versioning rules with an in-memory store and a fake download. */
class ListRefreshServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T03:00:00Z");

    private final FakeFetcher fetcher = new FakeFetcher();
    private final InMemoryStore store = new InMemoryStore();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private ListRefreshService service;
    private byte[] sample;

    @BeforeEach
    void setUp() throws IOException {
        sample = Samples.read("ofac-sdn-sample.xml");
        service = new ListRefreshService(
                fetcher, store, List.of(new OfacSdnParser()), Clock.fixed(NOW, ZoneOffset.UTC), meters);
    }

    @Test
    void firstDownload_createsVersion1_withChecksumUrlAndUtcTime() { // AC-US-01.1
        fetcher.next = sample;

        var result = service.refresh(ListSource.OFAC_SDN);

        assertThat(result).isEqualTo(new RefreshResult.Created(ListSource.OFAC_SDN, id(1), 3));
        ListVersion stored = store.current(ListSource.OFAC_SDN).orElseThrow();
        assertThat(stored.versionId()).isEqualTo(id(1));
        assertThat(stored.checksum().sha256Hex()).hasSize(64);
        assertThat(stored.sourceUrl()).isEqualTo(FakeFetcher.URL);
        assertThat(stored.downloadedAt()).isEqualTo(NOW);
        assertThat(store.entries.get(stored)).hasSize(3);
    }

    @Test
    void identicalFile_createsNoNewVersion() { // AC-US-01.2
        fetcher.next = sample;
        service.refresh(ListSource.OFAC_SDN);

        var result = service.refresh(ListSource.OFAC_SDN);

        assertThat(result).isEqualTo(new RefreshResult.Unchanged(ListSource.OFAC_SDN, id(1)));
        assertThat(store.all()).hasSize(1);
    }

    @Test
    void changedFile_createsNextSequence() {
        fetcher.next = sample;
        service.refresh(ListSource.OFAC_SDN);
        fetcher.next = new String(sample, StandardCharsets.UTF_8)
                .replace("TEST STAR", "TEST MOON")
                .getBytes(StandardCharsets.UTF_8);

        var result = service.refresh(ListSource.OFAC_SDN);

        assertThat(result).isEqualTo(new RefreshResult.Created(ListSource.OFAC_SDN, id(2), 3));
        assertThat(store.current(ListSource.OFAC_SDN).orElseThrow().versionId()).isEqualTo(id(2));
    }

    @Test
    void failedDownload_keepsPreviousVersion_andCountsFailure() { // AC-US-01.3
        fetcher.next = sample;
        service.refresh(ListSource.OFAC_SDN);
        fetcher.failWith = new ListFileFetcher.ListFetchException("HTTP 503");

        var result = service.refresh(ListSource.OFAC_SDN);

        assertThat(result).isInstanceOf(RefreshResult.Failed.class);
        assertThat(store.current(ListSource.OFAC_SDN).orElseThrow().versionId()).isEqualTo(id(1));
        assertThat(failureCount()).isEqualTo(1.0);
    }

    @Test
    void unparsableFile_isNotStored() {
        fetcher.next = "<sdnList/>".getBytes(StandardCharsets.UTF_8);

        var result = service.refresh(ListSource.OFAC_SDN);

        assertThat(result).isInstanceOf(RefreshResult.Failed.class);
        assertThat(store.all()).isEmpty();
        assertThat(failureCount()).isEqualTo(1.0);
    }

    private double failureCount() {
        return meters.get("rased.list.refresh.failures")
                .tag("source", "OFAC_SDN")
                .counter()
                .count();
    }

    private static ListVersionId id(long sequence) {
        return new ListVersionId("OFAC_SDN", sequence);
    }

    private static final class FakeFetcher implements ListFileFetcher {
        static final String URL = "https://example.test/SDN.XML";
        byte[] next;
        RuntimeException failWith;

        @Override
        public FetchedFile fetch(ListSource source) {
            if (failWith != null) {
                throw failWith;
            }
            return new FetchedFile(next, URL);
        }
    }

    private static final class InMemoryStore implements ListVersionStore {
        final Map<ListVersion, List<ListEntry>> entries = new java.util.HashMap<>();
        final Map<ListSource, ListVersion> current = new EnumMap<>(ListSource.class);

        @Override
        public Optional<ListVersion> latest(ListSource source) {
            return entries.keySet().stream()
                    .filter(v -> v.source() == source)
                    .max(Comparator.comparingLong(v -> v.versionId().sequence()));
        }

        @Override
        public Optional<ListVersion> current(ListSource source) {
            return Optional.ofNullable(current.get(source));
        }

        @Override
        public void saveAsCurrent(ListVersion version, byte[] rawFile, List<ListEntry> list) {
            entries.put(version, list);
            current.put(version.source(), version);
        }

        @Override
        public List<ListVersion> all() {
            return new ArrayList<>(entries.keySet());
        }
    }
}
