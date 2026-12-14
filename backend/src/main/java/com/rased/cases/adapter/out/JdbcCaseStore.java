package com.rased.cases.adapter.out;

import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL storage for cases (table {@code review_case}, V8__cases.sql). */
@Repository
class JdbcCaseStore implements CaseStore {

    private final JdbcClient jdbc;

    JdbcCaseStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean saveIfNew(ReviewCase c) {
        return jdbc.sql("insert into review_case (id, decision_id, payment_id, status, risk_score, hold_reasons,"
                                + " opened_at) values (?, ?, ?, ?, ?, ?, ?) on conflict (decision_id) do nothing")
                        .params(
                                c.id(),
                                c.decisionId(),
                                c.paymentId(),
                                c.status().name(),
                                c.riskScore(),
                                c.holdReasons().toArray(String[]::new),
                                Timestamp.from(c.openedAt().truncatedTo(ChronoUnit.MICROS)))
                        .update()
                == 1;
    }

    @Override
    public Page queue(Set<CaseStatus> statuses, int page, int size) {
        String[] wanted = statuses.stream().map(Enum::name).toArray(String[]::new);
        List<ReviewCase> items = jdbc.sql("select * from review_case where status = any(?)"
                        + " order by risk_score desc, opened_at, id limit ? offset ?")
                .params(wanted, size, (long) page * size)
                .query(JdbcCaseStore::toCase)
                .list();
        long total = jdbc.sql("select count(*) from review_case where status = any(?)")
                .param(wanted)
                .query(Long.class)
                .single();
        return new Page(items, page, size, total);
    }

    private static ReviewCase toCase(ResultSet rs, int row) throws SQLException {
        Array reasons = rs.getArray("hold_reasons");
        return new ReviewCase(
                rs.getObject("id", UUID.class),
                rs.getObject("decision_id", UUID.class),
                rs.getObject("payment_id", UUID.class),
                CaseStatus.valueOf(rs.getString("status")),
                rs.getBigDecimal("risk_score"),
                Arrays.asList((String[]) reasons.getArray()),
                rs.getTimestamp("opened_at").toInstant());
    }
}
