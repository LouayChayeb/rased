package com.rased.lists;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.PostgresTestcontainer;
import com.rased.TestJwts;
import com.rased.lists.port.ListVersionStore;
import com.rased.shared.ListVersionId;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Searching a list version's entries against real PostgreSQL. The version is written and read in
 * one transaction that is rolled back, so no other test ever sees it (they share the database and
 * look at the latest version of each list).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class ListEntriesIT {

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ListVersionStore store;

    @Autowired
    TransactionTemplate tx;

    @Test
    void searchesPrimaryNamesAndAliases_byPage() {
        tx.executeWithoutResult(status -> {
            long sequence = 900_000_000L + (long) (Math.random() * 99_000_000);
            UUID version = UUID.randomUUID();
            jdbc.sql("insert into list_version (id, source, sequence, checksum_sha256, source_url, downloaded_at,"
                            + " entry_count) values (?, 'OFAC_SDN', ?, ?, 'test', ?, 3)")
                    .params(version, sequence, "a".repeat(64), Timestamp.from(Instant.now()))
                    .update();
            UUID ali = entry(version, "SDN-1", "BIN ALI, Mohammed", 1971);
            entry(version, "SDN-2", "ACME SHIPPING", null);
            entry(version, "SDN-3", "ZED, Zara", 1980);
            jdbc.sql("insert into list_alias (id, list_entry_id, alias) values (?, ?, 'Abu Zayd')")
                    .params(UUID.randomUUID(), ali)
                    .update();
            var id = new ListVersionId("OFAC_SDN", sequence);

            var all = store.searchEntries(id, Optional.empty(), 0, 2).orElseThrow();
            assertThat(all.total()).isEqualTo(3);
            assertThat(all.items())
                    .extracting(ListVersionStore.EntryRow::primaryName)
                    .containsExactly("ACME SHIPPING", "BIN ALI, Mohammed");

            var byAlias = store.searchEntries(id, Optional.of("zayd"), 0, 50).orElseThrow();
            assertThat(byAlias.items())
                    .extracting(ListVersionStore.EntryRow::sourceRef)
                    .containsExactly("SDN-1");
            assertThat(byAlias.items().getFirst().aliases()).containsExactly("Abu Zayd");
            assertThat(byAlias.items().getFirst().birthYear()).isEqualTo(1971);

            assertThat(store.searchEntries(new ListVersionId("OFAC_SDN", sequence + 1), Optional.empty(), 0, 5))
                    .isEmpty();
            status.setRollbackOnly();
        });
    }

    @Test
    void unknownVersion_is404_andBadOne_is400() throws Exception {
        assertThat(send("/api/v1/lists/versions/OFAC_SDN%23999999999999/entries"))
                .isEqualTo(404);
        assertThat(send("/api/v1/lists/versions/nonsense/entries")).isEqualTo(400);
        assertThat(send("/api/v1/lists/versions/OFAC_SDN%231/entries?size=0")).isEqualTo(400);
    }

    private UUID entry(UUID version, String ref, String name, Integer birthYear) {
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into list_entry (id, list_version_id, source_ref, entity_type, primary_name, birth_year)"
                        + " values (?, ?, ?, 'INDIVIDUAL', ?, ?)")
                .params(id, version, ref, name, birthYear)
                .update();
        return id;
    }

    private int send(String path) throws Exception {
        return HttpClient.newHttpClient()
                .send(
                        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                                .header("Authorization", "Bearer " + TestJwts.user("admin1", "admin"))
                                .build(),
                        HttpResponse.BodyHandlers.discarding())
                .statusCode();
    }
}
