package com.rased.audit.adapter.out;

import com.rased.audit.domain.AuditEntry;
import com.rased.audit.domain.NewAuditEntry;
import com.rased.audit.port.AuditStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** PostgreSQL storage for the audit chain (table from V7__audit_log.sql). */
@Repository
class JdbcAuditStore implements AuditStore {

    /**
     * Key of the PostgreSQL advisory lock that serialises appends: an app-chosen number, held until
     * the transaction ends. While one append holds it, the next waits, so two entries can never
     * claim the same place in the chain.
     */
    static final long APPEND_LOCK = 0x5241534544_01L; // "RASED" + 01

    private final JdbcClient jdbc;

    JdbcAuditStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public AuditEntry append(NewAuditEntry entry) {
        jdbc.sql("select pg_advisory_xact_lock(?)").param(APPEND_LOCK).query().singleRow();
        AuditEntry last = jdbc.sql("select * from audit_entry order by seq desc limit 1")
                .query(JdbcAuditStore::toEntry)
                .optional()
                .orElse(null);
        // PostgreSQL keeps microseconds: hash the value exactly as it will be read back.
        var atMicros = new NewAuditEntry(
                entry.eventType(),
                entry.actor(),
                entry.at().truncatedTo(ChronoUnit.MICROS),
                entry.listVersion(),
                entry.ruleVersion(),
                entry.modelVersion(),
                entry.payload());
        AuditEntry next = AuditEntry.next(last, atMicros);
        jdbc.sql("insert into audit_entry (seq, event_type, actor, at, list_version, rule_version, model_version,"
                        + " payload, prev_hash, hash) values (?, ?, ?, ?, ?, ?, ?, ?::json, ?, ?)")
                .params(
                        next.seq(),
                        next.eventType(),
                        next.actor(),
                        Timestamp.from(next.at()),
                        next.listVersion(),
                        next.ruleVersion(),
                        next.modelVersion(),
                        next.payload(),
                        next.prevHash(),
                        next.hash())
                .update();
        return next;
    }

    @Override
    public List<AuditEntry> page(long afterSeq, int limit) {
        return jdbc.sql("select * from audit_entry where seq > ? order by seq limit ?")
                .params(afterSeq, limit)
                .query(JdbcAuditStore::toEntry)
                .list();
    }

    @Override
    public List<Linked> recent(
            Optional<Long> beforeSeq, Optional<String> eventType, Optional<String> actor, int limit) {
        var where = new StringBuilder(" where true");
        var params = new ArrayList<Object>();
        beforeSeq.ifPresent(s -> {
            where.append(" and a.seq < ?");
            params.add(s);
        });
        filters(where, params, eventType, actor, "a.");
        params.add(limit);
        return jdbc.sql("select a.*, p.hash as previous_hash from audit_entry a"
                        + " left join audit_entry p on p.seq = a.seq - 1"
                        + where
                        + " order by a.seq desc limit ?")
                .params(params)
                .query((rs, row) -> new Linked(toEntry(rs, row), Optional.ofNullable(rs.getString("previous_hash"))))
                .list();
    }

    @Override
    public long count(Optional<String> eventType, Optional<String> actor) {
        var where = new StringBuilder(" where true");
        var params = new ArrayList<Object>();
        filters(where, params, eventType, actor, "");
        return jdbc.sql("select count(*) from audit_entry" + where)
                .params(params)
                .query(Long.class)
                .single();
    }

    @Override
    public List<String> eventTypes() {
        return jdbc.sql("select distinct event_type from audit_entry order by 1")
                .query(String.class)
                .list();
    }

    private static void filters(
            StringBuilder where,
            List<Object> params,
            Optional<String> eventType,
            Optional<String> actor,
            String alias) {
        eventType.ifPresent(t -> {
            where.append(" and ").append(alias).append("event_type = ?");
            params.add(t);
        });
        actor.ifPresent(a -> {
            where.append(" and ").append(alias).append("actor = ?");
            params.add(a);
        });
    }

    private static AuditEntry toEntry(ResultSet rs, int row) throws SQLException {
        return new AuditEntry(
                rs.getLong("seq"),
                rs.getString("event_type"),
                rs.getString("actor"),
                rs.getTimestamp("at").toInstant(),
                rs.getString("list_version"),
                rs.getString("rule_version"),
                rs.getString("model_version"),
                rs.getString("payload"),
                rs.getString("prev_hash"),
                rs.getString("hash"));
    }
}
