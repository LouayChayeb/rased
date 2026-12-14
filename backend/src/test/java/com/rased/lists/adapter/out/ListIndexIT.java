package com.rased.lists.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.rased.ElasticsearchTestcontainer;
import com.rased.PostgresTestcontainer;
import com.rased.lists.application.ListRefreshService;
import com.rased.lists.application.RefreshResult;
import com.rased.lists.domain.Checksum;
import com.rased.lists.domain.EntityType;
import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.domain.Samples;
import com.rased.lists.port.ListFileFetcher;
import com.rased.lists.port.ListFileFetcher.FetchedFile;
import com.rased.shared.ListVersionId;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** TC-02 against a real Elasticsearch: index per version, counts, alias switch (US-02). */
@SpringBootTest
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, ElasticsearchTestcontainer.class})
class ListIndexIT {

    @Autowired
    ElasticsearchListIndex index;

    @Autowired
    ElasticsearchClient client;

    @Autowired
    ListRefreshService refreshService;

    @MockitoBean
    ListFileFetcher fetcher;

    @Test
    @SuppressWarnings("unchecked")
    void build_indexesEveryEntry_withNormalisedTokensAndKeys() throws IOException { // AC-US-02.1
        ListVersion v = version(ListSource.OFAC_SDN, 100);
        List<ListEntry> entries =
                List.of(entry("A1", "Mohamed Ben Ali", "Muhammad bin Aly"), entry("A2", "Acme Test", "محمد"));

        long count = index.build(v, entries);

        assertThat(count).isEqualTo(2);
        var doc = client.get(g -> g.index(ElasticsearchListIndex.indexName(v)).id("A1"), Map.class)
                .source();
        assertThat((List<Object>) doc.get("tokens")).contains("BIN", "mohamed", "muhammad", "aly");
        assertThat((List<Object>) doc.get("keys")).contains("mhmd", "l");
        assertThat(doc.get("list_version")).isEqualTo("OFAC_SDN#100");
    }

    @Test
    void rebuildingTheSameVersion_replacesTheIndex() {
        ListVersion v = version(ListSource.OFAC_SDN, 101);
        index.build(v, List.of(entry("B1", "One"), entry("B2", "Two"), entry("B3", "Three")));

        long count = index.build(v, List.of(entry("B1", "One")));

        assertThat(count).isEqualTo(1);
    }

    @Test
    void switchCurrent_movesBothAliases_inOneStep() throws IOException {
        ListVersion v1 = version(ListSource.UN_CONSOLIDATED, 200);
        ListVersion v2 = version(ListSource.UN_CONSOLIDATED, 201);
        index.build(v1, List.of(entry("C1", "First")));
        index.build(v2, List.of(entry("C1", "First"), entry("C2", "Second")));
        index.switchCurrent(v1);

        index.switchCurrent(v2);

        String alias = ElasticsearchListIndex.currentAlias(ListSource.UN_CONSOLIDATED);
        assertThat(index.indicesWithAlias(alias)).containsExactly(ElasticsearchListIndex.indexName(v2));
        assertThat(index.indicesWithAlias(ElasticsearchListIndex.ALL_CURRENT))
                .contains(ElasticsearchListIndex.indexName(v2))
                .doesNotContain(ElasticsearchListIndex.indexName(v1));
        assertThat(client.count(c -> c.index(alias)).count()).isEqualTo(2);
    }

    @Test
    void fullRefresh_storesIndexesAndSwitches() throws IOException { // TC-01 + TC-02 end to end
        when(fetcher.fetch(ListSource.OFAC_SDN))
                .thenReturn(new FetchedFile(Samples.read("ofac-sdn-sample.xml"), "https://example.test/SDN.XML"));

        var result = refreshService.refresh(ListSource.OFAC_SDN);

        // ITs share one database and Elasticsearch (Spring reuses the test context), and other ITs
        // publish the same sample file. Whichever runs first creates the version; the rest find
        // it unchanged. Either way the sample must now be indexed and current.
        assertThat(result).isInstanceOfAny(RefreshResult.Created.class, RefreshResult.Unchanged.class);
        String alias = ElasticsearchListIndex.currentAlias(ListSource.OFAC_SDN);
        assertThat(client.count(c -> c.index(alias)).count()).isEqualTo(3);
        var hits = client.search(
                        s -> s.index(alias)
                                .query(q -> q.term(t -> t.field("keys").value("mhmd"))),
                        Map.class)
                .hits()
                .hits();
        assertThat(hits).extracting(h -> h.id()).containsExactly("900001");
    }

    private static ListVersion version(ListSource source, long sequence) {
        return new ListVersion(
                UUID.randomUUID(),
                new ListVersionId(source.name(), sequence),
                Checksum.of(new byte[] {(byte) sequence}),
                "https://example.test",
                Instant.parse("2026-12-14T03:00:00Z"),
                1);
    }

    private static ListEntry entry(String ref, String name, String... aliases) {
        return new ListEntry(
                ref, EntityType.INDIVIDUAL, name, List.of(aliases), Optional.empty(), Optional.of(1970), List.of());
    }
}
