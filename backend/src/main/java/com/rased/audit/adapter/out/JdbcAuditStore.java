package com.rased.audit.adapter.out;

import com.rased.audit.domain.AuditEntry;
import com.rased.audit.domain.NewAuditEntry;
import com.rased.audit.port.AuditStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.temporal.ChronoUnit;
import java.util.List;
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
