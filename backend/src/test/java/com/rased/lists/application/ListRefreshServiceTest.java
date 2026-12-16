package com.rased.lists.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.lists.api.ListVersionPublished;
import com.rased.lists.api.PublishedListVersion;
import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.domain.OfacSdnParser;
import com.rased.lists.domain.Samples;
import com.rased.lists.port.ListFileFetcher;
import com.rased.lists.port.ListIndex;
import com.rased.lists.port.ListVersionStore;
import com.rased.lists.port.ListVersionSummary;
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
import org.springframework.transaction.support.TransactionOperations;

/** TC-01 at unit level: versioning rules with an in-memory store and a fake download. */
class ListRefreshServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T03:00:00Z");

    private final FakeFetcher fetcher = new FakeFetcher();
    private final InMemoryStore store = new InMemoryStore();
    private final FakeIndex index = new FakeIndex();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final List<Object> published = new ArrayList<>();
    private ListRefreshService service;
    private byte[] sample;

    @BeforeEach
    void setUp() throws IOException {
        sample = Samples.read("ofac-sdn-sample.xml");
        service = new ListRefreshService(
                fetcher,
                store,
                index,
                List.of(new OfacSdnParser()),
                Clock.fixed(NOW, ZoneOffset.UTC),
                meters,
                published::add,
                TransactionOperations.withoutTransaction());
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
    void replayLookup_givesTheExactVersion_andRebuildsAnIndexElasticsearchLost() { // AC-US-25.2
        fetcher.next = sample;
        service.refresh(ListSource.OFAC_SDN);
        var lists = new CurrentListVersions(store, index);

        assertThat(lists.versions(List.of(id(1)))).containsExactly(new PublishedListVersion(id(1), "index-OFAC_SDN#1"));
        assertThat(index.built).as("index exists, nothing rebuilt").containsExactly(id(1));

        index.built.clear();
        assertThat(lists.versions(List.of(id(1)))).hasSize(1);
        assertThat(index.built).as("rebuilt from the stored entries").containsExactly(id(1));
    }

    @Test
    void replayLookup_refusesAVersionThatWasNeverStored() {
        var lists = new CurrentListVersions(store, index);

        assertThatThrownBy(() -> lists.versions(List.of(id(7))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("OFAC_SDN#7");
    }

    @Test
    void downloadNow_runsInTheBackground_oneAtATime() throws InterruptedException {
        fetcher.next = sample;
        fetcher.gate = new java.util.concurrent.CountDownLatch(1);
        var runner = new ListRefreshRunner(service);

        assertThat(runner.startAll("test")).isTrue();
        assertThat(runner.isRunning()).isTrue();
        assertThat(runner.startAll("test again"))
                .as("a second press while running starts nothing")
                .isFalse();

        fetcher.gate.countDown();
        for (int i = 0; i < 200 && runner.isRunning(); i++) {
            Thread.sleep(10);
        }
        assertThat(runner.isRunning()).isFalse();
        assertThat(store.current(ListSource.OFAC_SDN)).isPresent();
        assertThat(runner.startAll("later")).isTrue();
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
        fetcher.next = changed(sample);

        var result = service.refresh(ListSource.OFAC_SDN);

        assertThat(result).isEqualTo(new RefreshResult.Created(ListSource.OFAC_SDN, id(2), 3));
        assertThat(store.current(ListSource.OFAC_SDN).orElseThrow().versionId()).isEqualTo(id(2));
    }

    @Test
    void firstVersion_isAnnounced_withNothingToRescreen() {
        fetcher.next = sample;

        service.refresh(ListSource.OFAC_SDN);

        assertThat(published).containsExactly(new ListVersionPublished(id(1), Optional.empty(), List.of()));
    }

    @Test
    void renamedEntry_isAnnounced_withOnlyItsNewName() { // FR-LST-04
        fetcher.next = sample;
        service.refresh(ListSource.OFAC_SDN);
        fetcher.next = changed(sample);

        service.refresh(ListSource.OFAC_SDN);

        var event = (ListVersionPublished) published.getLast();
        assertThat(event.versionId()).isEqualTo(id(2));
        assertThat(event.previous()).contains(id(1));
        assertThat(event.added()).singleElement().satisfies(e -> {
            assertThat(e.names()).singleElement().asString().contains("TEST MOON");
            assertThat(e.names().toString()).doesNotContain("TEST STAR");
        });
    }

    @Test
    void failedIndex_announcesNothing() {
        fetcher.next = sample;
        service.refresh(ListSource.OFAC_SDN);
        published.clear();
        index.loseOneDocument = true;
        fetcher.next = changed(sample);

        service.refresh(ListSource.OFAC_SDN);

        assertThat(published).isEmpty();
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

    @Test
    void newVersion_isIndexed_beforeItBecomesCurrent() { // US-02
        fetcher.next = sample;

        service.refresh(ListSource.OFAC_SDN);

        assertThat(index.built).containsExactly(id(1));
        assertThat(index.aliasTarget).isEqualTo(id(1));
    }

    @Test
    void indexCountDifferentFromParsedCount_keepsPreviousVersionCurrent() { // AC-US-02.1
        fetcher.next = sample;
        service.refresh(ListSource.OFAC_SDN);
        index.loseOneDocument = true;
        fetcher.next = changed(sample);

        var result = service.refresh(ListSource.OFAC_SDN);

        assertThat(result).isInstanceOf(RefreshResult.Failed.class);
        assertThat(store.current(ListSource.OFAC_SDN).orElseThrow().versionId()).isEqualTo(id(1));
        assertThat(index.aliasTarget).isEqualTo(id(1));
    }

    @Test
    void indexingFailure_doesNotSwitch_andNextRefreshResumes() { // AC-US-02.2
        fetcher.next = sample;
        service.refresh(ListSource.OFAC_SDN);
        fetcher.next = changed(sample);
        index.failNextBuild = true;

        var failed = service.refresh(ListSource.OFAC_SDN);

        assertThat(failed).isInstanceOf(RefreshResult.Failed.class);
        assertThat(store.latest(ListSource.OFAC_SDN).orElseThrow().versionId()).isEqualTo(id(2));
        assertThat(store.current(ListSource.OFAC_SDN).orElseThrow().versionId()).isEqualTo(id(1));
        assertThat(index.aliasTarget).isEqualTo(id(1));

        var resumed = service.refresh(ListSource.OFAC_SDN); // same file again

        assertThat(resumed).isEqualTo(new RefreshResult.Created(ListSource.OFAC_SDN, id(2), 3));
        assertThat(store.current(ListSource.OFAC_SDN).orElseThrow().versionId()).isEqualTo(id(2));
        assertThat(index.aliasTarget).isEqualTo(id(2));
        assertThat(store.all()).hasSize(2);
    }

    private static byte[] changed(byte[] file) {
        return new String(file, StandardCharsets.UTF_8)
                .replace("TEST STAR", "TEST MOON")
                .getBytes(StandardCharsets.UTF_8);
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
        java.util.concurrent.CountDownLatch gate;

        @Override
        public FetchedFile fetch(ListSource source) {
            if (gate != null) {
                try {
                    gate.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (failWith != null) {
                throw failWith;
            }
            return new FetchedFile(next, URL);
        }
    }

    private static final class FakeIndex implements ListIndex {
        final List<ListVersionId> built = new ArrayList<>();
        ListVersionId aliasTarget;
        boolean failNextBuild;
        boolean loseOneDocument;

        @Override
        public long build(ListVersion version, List<ListEntry> entries) {
            if (failNextBuild) {
                failNextBuild = false;
                throw new IllegalStateException("Elasticsearch unavailable");
            }
            built.add(version.versionId());
            return loseOneDocument ? entries.size() - 1 : entries.size();
        }

        @Override
        public void switchCurrent(ListVersion version) {
            aliasTarget = version.versionId();
        }

        @Override
        public boolean exists(ListVersion version) {
            return built.contains(version.versionId());
        }

        @Override
        public String searchIndex(ListVersion version) {
            return "index-" + version.versionId();
        }
    }

    private static final class InMemoryStore implements ListVersionStore {
        @Override
        public Optional<EntryPage> searchEntries(ListVersionId id, Optional<String> text, int page, int size) {
            throw new UnsupportedOperationException();
        }

        final Map<ListVersion, List<ListEntry>> entries = new java.util.HashMap<>();
        final Map<ListVersion, byte[]> files = new java.util.HashMap<>();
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
        public void save(ListVersion version, byte[] rawFile, List<ListEntry> list) {
            entries.put(version, list);
            files.put(version, rawFile);
        }

        @Override
        public Optional<ListVersion> find(ListVersionId id) {
            return entries.keySet().stream()
                    .filter(v -> v.versionId().equals(id))
                    .findFirst();
        }

        @Override
        public List<ListEntry> entries(ListVersion version) {
            return entries.get(version);
        }

        @Override
        public byte[] rawFile(ListVersion version) {
            return files.get(version);
        }

        @Override
        public void makeCurrent(ListVersion version) {
            current.put(version.source(), version);
        }

        @Override
        public List<ListVersion> all() {
            return new ArrayList<>(entries.keySet());
        }

        @Override
        public List<ListVersionSummary> summaries() {
            return List.of();
        }
    }
}
