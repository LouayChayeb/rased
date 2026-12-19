package com.rased.lists.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.PostgresTestcontainer;
import com.rased.lists.domain.Checksum;
import com.rased.lists.domain.EntityType;
import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.port.ListVersionStore;
import com.rased.shared.ListVersionId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/** TC-01 against a real PostgreSQL: storage, current pointer and immutability (AC-US-01.4). */
@SpringBootTest
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class JdbcListVersionStoreIT {

    @Autowired
    ListVersionStore store;

    @Autowired
    JdbcClient jdbc;

    @Test
    void savedVersion_isCurrent_withEntriesAndAliases() {
        ListVersion v1 = version(ListSource.UN_CONSOLIDATED, 1, "a");

        saveAsCurrent(v1, new byte[] {1, 2, 3}, List.of(entry("QDi.1"), entry("QDi.2")));

        assertThat(store.current(ListSource.UN_CONSOLIDATED)).contains(v1);
        assertThat(store.latest(ListSource.UN_CONSOLIDATED)).contains(v1);
        assertThat(count("select count(*) from list_entry where list_version_id = ?", v1.id()))
                .isEqualTo(2);
        assertThat(count(
                        "select count(*) from list_alias a join list_entry e on e.id = a.list_entry_id"
                                + " where e.list_version_id = ?",
                        v1.id()))
                .isEqualTo(6);
        assertThat(count(
                        "select count(*) from list_alias a join list_entry e on e.id = a.list_entry_id"
                                + " where e.list_version_id = ? and a.weak",
                        v1.id()))
                .isEqualTo(2);
    }

    @Test
    void newerVersion_movesCurrentPointer() {
        ListVersion v1 = version(ListSource.OFAC_SDN, 1, "b");
        ListVersion v2 = version(ListSource.OFAC_SDN, 2, "c");
        saveAsCurrent(v1, new byte[] {1}, List.of(entry("1")));

        saveAsCurrent(v2, new byte[] {2}, List.of(entry("1")));

        assertThat(store.current(ListSource.OFAC_SDN)).contains(v2);
    }

    @Test
    void storedVersion_cannotBeUpdatedOrDeleted() { // AC-US-01.4
        ListVersion v = version(ListSource.OFAC_SDN, 10, "d");
        saveAsCurrent(v, new byte[] {1}, List.of(entry("9")));

        assertThatThrownBy(() -> jdbc.sql("update list_version set entry_count = 99 where id = ?")
                        .param(v.id())
                        .update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.sql("delete from list_entry where list_version_id = ?")
                        .param(v.id())
                        .update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.sql("update list_version_file set content = ? where list_version_id = ?")
                        .params(new byte[] {9}, v.id())
                        .update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void failedSave_leavesNothingBehind() {
        ListVersion v = version(ListSource.OFAC_SDN, 20, "e");
        saveAsCurrent(v, new byte[] {1}, List.of(entry("1")));
        ListVersion sameSequence = version(ListSource.OFAC_SDN, 20, "f");

        assertThatThrownBy(() -> store.save(sameSequence, new byte[] {2}, List.of(entry("2"))))
                .isInstanceOf(DataAccessException.class);

        assertThat(count("select count(*) from list_version_file where list_version_id = ?", sameSequence.id()))
                .isZero();
        assertThat(store.current(ListSource.OFAC_SDN)).contains(v);
    }

    private void saveAsCurrent(ListVersion version, byte[] file, List<ListEntry> entries) {
        store.save(version, file, entries);
        store.makeCurrent(version);
    }

    @Test
    void rawFile_isReturnedAsStored() {
        ListVersion v = version(ListSource.UN_CONSOLIDATED, 30, "0");
        store.save(v, new byte[] {7, 8, 9}, List.of(entry("x")));

        assertThat(store.rawFile(v)).containsExactly(7, 8, 9);
        assertThat(store.current(ListSource.UN_CONSOLIDATED).filter(c -> c.id().equals(v.id())))
                .isEmpty();
    }

    @Test
    void oldVersion_isFoundById_withItsEntriesAsStored() { // replay, AC-US-25.2
        ListVersion v = version(ListSource.UN_CONSOLIDATED, 4000 + System.nanoTime() % 100000, "1");
        ListEntry bare = new ListEntry(
                "QDe.9", EntityType.ENTITY, "Test Company", List.of(), Optional.empty(), Optional.empty(), List.of());
        store.save(v, new byte[] {1}, List.of(entry("QDi.7"), bare));

        assertThat(store.find(v.versionId())).contains(v);
        assertThat(store.find(new ListVersionId("UN_CONSOLIDATED", 999_999_999)))
                .isEmpty();
        assertThat(store.entries(v))
                .usingRecursiveFieldByFieldElementComparatorIgnoringFields("aliases", "weakAliases")
                .as("ordered by the list's own reference")
                .containsExactly(bare, entry("QDi.7"));
        assertThat(store.entries(v).getLast().aliases())
                .containsExactlyInAnyOrderElementsOf(entry("QDi.7").aliases());
        assertThat(store.entries(v).getLast().weakAliases())
                .containsExactlyInAnyOrderElementsOf(entry("QDi.7").weakAliases());
    }

    private long count(String sql, UUID id) {
        return jdbc.sql(sql).param(id).query(Long.class).single();
    }

    private static ListVersion version(ListSource source, long sequence, String checksumChar) {
        return new ListVersion(
                UUID.randomUUID(),
                new ListVersionId(source.name(), sequence),
                new Checksum(checksumChar.repeat(64)),
                "https://example.test/list.xml",
                Instant.parse("2026-12-14T03:00:00Z").plusSeconds(sequence),
                1);
    }

    private static ListEntry entry(String ref) {
        return new ListEntry(
                ref,
                EntityType.INDIVIDUAL,
                "Test Person " + ref,
                List.of("Alias One " + ref, "عبد الله " + ref),
                Optional.of(LocalDate.of(1970, 1, 1)),
                Optional.of(1970),
                List.of("Testland"),
                List.of("Abu Weak " + ref));
    }
}
