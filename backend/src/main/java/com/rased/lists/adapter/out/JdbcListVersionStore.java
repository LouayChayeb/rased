package com.rased.lists.adapter.out;

import com.rased.lists.domain.Checksum;
import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.port.ListVersionStore;
import com.rased.shared.ListVersionId;
import java.sql.Array;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** PostgreSQL storage for list versions (tables from V2__list_versions.sql). */
@Repository
class JdbcListVersionStore implements ListVersionStore {

    private static final String VERSION_COLUMNS =
            "v.id, v.source, v.sequence, v.checksum_sha256, v.source_url, v.downloaded_at, v.entry_count";
    private static final int BATCH = 1000;

    private final JdbcClient jdbc;
    private final JdbcTemplate template;

    JdbcListVersionStore(JdbcClient jdbc, JdbcTemplate template) {
        this.jdbc = jdbc;
        this.template = template;
    }

    @Override
    public Optional<ListVersion> latest(ListSource source) {
        return jdbc.sql("select " + VERSION_COLUMNS + " from list_version v where v.source = ?"
                        + " order by v.sequence desc limit 1")
                .param(source.name())
                .query(JdbcListVersionStore::toVersion)
                .optional();
    }

    @Override
    public Optional<ListVersion> current(ListSource source) {
        return jdbc.sql("select " + VERSION_COLUMNS + " from list_current c"
                        + " join list_version v on v.id = c.list_version_id where c.source = ?")
                .param(source.name())
                .query(JdbcListVersionStore::toVersion)
                .optional();
    }

    @Override
    public List<ListVersion> all() {
        return jdbc.sql("select " + VERSION_COLUMNS + " from list_version v order by v.downloaded_at desc, v.source")
                .query(JdbcListVersionStore::toVersion)
                .list();
    }

    @Override
    @Transactional
    public void save(ListVersion version, byte[] rawFile, List<ListEntry> entries) {
        jdbc.sql("insert into list_version (id, source, sequence, checksum_sha256, source_url, downloaded_at,"
                        + " entry_count) values (?, ?, ?, ?, ?, ?, ?)")
                .params(
                        version.id(),
                        version.versionId().source(),
                        version.versionId().sequence(),
                        version.checksum().sha256Hex(),
                        version.sourceUrl(),
                        Timestamp.from(version.downloadedAt()),
                        version.entryCount())
                .update();
        jdbc.sql("insert into list_version_file (list_version_id, content) values (?, ?)")
                .params(version.id(), rawFile)
                .update();
        insertEntries(version.id(), entries);
    }

    @Override
    public byte[] rawFile(ListVersion version) {
        return jdbc.sql("select content from list_version_file where list_version_id = ?")
                .param(version.id())
                .query(byte[].class)
                .single();
    }

    @Override
    public void makeCurrent(ListVersion version) {
        jdbc.sql("insert into list_current (source, list_version_id, switched_at) values (?, ?, now())"
                        + " on conflict (source) do update set list_version_id = excluded.list_version_id,"
                        + " switched_at = excluded.switched_at")
                .params(version.versionId().source(), version.id())
                .update();
    }

    private void insertEntries(UUID versionId, List<ListEntry> entries) {
        var entryRows = new ArrayList<Object[]>();
        var aliasRows = new ArrayList<Object[]>();
        for (ListEntry e : entries) {
            UUID entryId = UUID.randomUUID();
            entryRows.add(new Object[] {
                entryId,
                versionId,
                e.sourceRef(),
                e.type().name(),
                e.primaryName(),
                e.dateOfBirth().map(Date::valueOf).orElse(null),
                e.birthYear().orElse(null),
                e.nationalities().toArray(String[]::new)
            });
            for (String alias : e.aliases()) {
                aliasRows.add(new Object[] {UUID.randomUUID(), entryId, alias});
            }
        }
        template.batchUpdate(
                "insert into list_entry (id, list_version_id, source_ref, entity_type, primary_name,"
                        + " date_of_birth, birth_year, nationalities) values (?, ?, ?, ?, ?, ?, ?, ?)",
                entryRows,
                BATCH,
                JdbcListVersionStore::setEntry);
        template.batchUpdate(
                "insert into list_alias (id, list_entry_id, alias) values (?, ?, ?)", aliasRows, BATCH, (ps, r) -> {
                    ps.setObject(1, r[0]);
                    ps.setObject(2, r[1]);
                    ps.setString(3, (String) r[2]);
                });
    }

    private static void setEntry(PreparedStatement ps, Object[] r) throws SQLException {
        ps.setObject(1, r[0]);
        ps.setObject(2, r[1]);
        ps.setString(3, (String) r[2]);
        ps.setString(4, (String) r[3]);
        ps.setString(5, (String) r[4]);
        ps.setObject(6, r[5], Types.DATE);
        ps.setObject(7, r[6], Types.INTEGER);
        Array nationalities = ps.getConnection().createArrayOf("text", (String[]) r[7]);
        ps.setArray(8, nationalities);
    }

    private static ListVersion toVersion(ResultSet rs, int row) throws SQLException {
        return new ListVersion(
                rs.getObject("id", UUID.class),
                new ListVersionId(rs.getString("source"), rs.getLong("sequence")),
                new Checksum(rs.getString("checksum_sha256")),
                rs.getString("source_url"),
                rs.getTimestamp("downloaded_at").toInstant(),
                rs.getInt("entry_count"));
    }
}
