package com.rased.lists.adapter.out;

import com.rased.lists.domain.Checksum;
import com.rased.lists.domain.EntityType;
import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.port.ListVersionStore;
import com.rased.lists.port.ListVersionSummary;
import com.rased.shared.Ids;
import com.rased.shared.ListVersionId;
import java.sql.Array;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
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
    public Optional<ListVersion> find(ListVersionId id) {
        return jdbc.sql("select " + VERSION_COLUMNS + " from list_version v where v.source = ? and v.sequence = ?")
                .params(id.source(), id.sequence())
                .query(JdbcListVersionStore::toVersion)
                .optional();
    }

    @Override
    public List<ListEntry> entries(ListVersion version) {
        var aliases = new HashMap<UUID, List<String>>();
        var weakAliases = new HashMap<UUID, List<String>>();
        jdbc.sql("select a.list_entry_id, a.alias, a.weak from list_alias a join list_entry e on e.id = a.list_entry_id"
                        + " where e.list_version_id = ? order by a.list_entry_id, a.alias")
                .param(version.id())
                .query(rs -> {
                    (rs.getBoolean("weak") ? weakAliases : aliases)
                            .computeIfAbsent(rs.getObject("list_entry_id", UUID.class), k -> new ArrayList<>())
                            .add(rs.getString("alias"));
                });
        return jdbc.sql("select id, source_ref, entity_type, primary_name, date_of_birth, birth_year, nationalities"
                        + " from list_entry where list_version_id = ? order by source_ref")
                .param(version.id())
                .query((rs, row) -> {
                    Date dob = rs.getDate("date_of_birth");
                    Object year = rs.getObject("birth_year");
                    return new ListEntry(
                            rs.getString("source_ref"),
                            EntityType.valueOf(rs.getString("entity_type")),
                            rs.getString("primary_name"),
                            aliases.getOrDefault(rs.getObject("id", UUID.class), List.of()),
                            Optional.ofNullable(dob).map(Date::toLocalDate),
                            Optional.ofNullable(year).map(y -> ((Number) y).intValue()),
                            List.of((String[]) rs.getArray("nationalities").getArray()),
                            weakAliases.getOrDefault(rs.getObject("id", UUID.class), List.of()));
                })
                .list();
    }

    @Override
    public List<ListVersion> all() {
        return jdbc.sql("select " + VERSION_COLUMNS + " from list_version v order by v.downloaded_at desc, v.source")
                .query(JdbcListVersionStore::toVersion)
                .list();
    }

    @Override
    public List<ListVersionSummary> summaries() {
        return jdbc.sql("""
                        select v.source, v.sequence, v.downloaded_at, v.checksum_sha256, v.source_url, v.entry_count,
                               c.list_version_id is not null as is_current,
                               case when p.id is null then v.entry_count else (
                                   select count(*) from list_entry e
                                   where e.list_version_id = v.id
                                     and not exists (select 1 from list_entry pe
                                                     where pe.list_version_id = p.id and pe.source_ref = e.source_ref))
                               end as added,
                               case when p.id is null then 0 else (
                                   select count(*) from list_entry pe
                                   where pe.list_version_id = p.id
                                     and not exists (select 1 from list_entry e
                                                     where e.list_version_id = v.id and e.source_ref = pe.source_ref))
                               end as removed
                        from list_version v
                        left join list_current c on c.list_version_id = v.id
                        left join list_version p on p.source = v.source and p.sequence = v.sequence - 1
                        order by v.downloaded_at desc, v.source
                        """)
                .query((rs, row) -> new ListVersionSummary(
                        new ListVersionId(rs.getString("source"), rs.getLong("sequence")).toString(),
                        rs.getString("source"),
                        rs.getLong("sequence"),
                        rs.getTimestamp("downloaded_at").toInstant(),
                        rs.getString("checksum_sha256"),
                        rs.getString("source_url"),
                        rs.getInt("entry_count"),
                        rs.getInt("added"),
                        rs.getInt("removed"),
                        rs.getBoolean("is_current")))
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
            UUID entryId = Ids.newId();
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
                aliasRows.add(new Object[] {Ids.newId(), entryId, alias, false});
            }
            for (String alias : e.weakAliases()) {
                aliasRows.add(new Object[] {Ids.newId(), entryId, alias, true});
            }
        }
        template.batchUpdate(
                "insert into list_entry (id, list_version_id, source_ref, entity_type, primary_name,"
                        + " date_of_birth, birth_year, nationalities) values (?, ?, ?, ?, ?, ?, ?, ?)",
                entryRows,
                BATCH,
                JdbcListVersionStore::setEntry);
        template.batchUpdate(
                "insert into list_alias (id, list_entry_id, alias, weak) values (?, ?, ?, ?)",
                aliasRows,
                BATCH,
                (ps, r) -> {
                    ps.setObject(1, r[0]);
                    ps.setObject(2, r[1]);
                    ps.setString(3, (String) r[2]);
                    ps.setBoolean(4, (Boolean) r[3]);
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

    @Override
    public Optional<EntryPage> searchEntries(ListVersionId id, Optional<String> text, int page, int size) {
        Optional<UUID> versionId = jdbc.sql("select id from list_version where source = ? and sequence = ?")
                .params(id.source(), id.sequence())
                .query(UUID.class)
                .optional();
        if (versionId.isEmpty()) {
            return Optional.empty();
        }
        String where = " where e.list_version_id = ?";
        var params = new ArrayList<Object>(List.of(versionId.get()));
        if (text.isPresent()) {
            String like = "%"
                    + text.get()
                            .toLowerCase(Locale.ROOT)
                            .replace("\\", "\\\\")
                            .replace("%", "\\%")
                            .replace("_", "\\_") + "%";
            where += " and (lower(e.primary_name) like ? or exists (select 1 from list_alias a"
                    + " where a.list_entry_id = e.id and lower(a.alias) like ?))";
            params.add(like);
            params.add(like);
        }
        long total = jdbc.sql("select count(*) from list_entry e" + where)
                .params(params)
                .query(Long.class)
                .single();
        var pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add((long) page * size);
        List<EntryRow> items = jdbc.sql(
                        "select e.source_ref, e.entity_type, e.primary_name, e.birth_year, e.nationalities,"
                                + " coalesce((select array_agg(a.alias order by a.alias) from list_alias a"
                                + " where a.list_entry_id = e.id), '{}') as aliases from list_entry e"
                                + where
                                + " order by e.primary_name, e.source_ref limit ? offset ?")
                .params(pageParams)
                .query((rs, row) -> new EntryRow(
                        rs.getString("source_ref"),
                        rs.getString("entity_type"),
                        rs.getString("primary_name"),
                        List.of((String[]) rs.getArray("aliases").getArray()),
                        rs.getObject("birth_year", Integer.class),
                        List.of((String[]) rs.getArray("nationalities").getArray())))
                .list();
        return Optional.of(new EntryPage(items, page, size, total));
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
