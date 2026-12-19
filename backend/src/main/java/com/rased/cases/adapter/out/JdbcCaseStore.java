package com.rased.cases.adapter.out;

import com.rased.cases.domain.Approval;
import com.rased.cases.domain.CaseAction;
import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL storage for cases (tables from V8__cases.sql and V9__case_actions.sql). */
@Repository
class JdbcCaseStore implements CaseStore {

    private final JdbcClient jdbc;

    JdbcCaseStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean saveIfNew(ReviewCase c) {
        // Either unique key (decision, or payment + list entry) makes a repeated event a no-op.
        return jdbc.sql("insert into review_case (id, decision_id, list_version, list_entry_ref, list_party,"
                                + " payment_id, status, risk_score, hold_reasons, opened_at)"
                                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict do nothing")
                        .params(
                                c.id(),
                                c.decisionId().orElse(null),
                                c.listMatch()
                                        .map(ReviewCase.ListMatch::listVersion)
                                        .orElse(null),
                                c.listMatch()
                                        .map(ReviewCase.ListMatch::entryRef)
                                        .orElse(null),
                                c.listMatch().map(ReviewCase.ListMatch::party).orElse(null),
                                c.paymentId(),
                                c.status().name(),
                                c.riskScore(),
                                c.holdReasons().toArray(String[]::new),
                                ts(c.openedAt()))
                        .update()
                == 1;
    }

    @Override
    public Map<CaseStatus, Long> countByStatus() {
        var counts = new EnumMap<CaseStatus, Long>(CaseStatus.class);
        jdbc.sql("select status, count(*) as n from review_case group by status")
                .query((rs, row) -> counts.put(CaseStatus.valueOf(rs.getString("status")), rs.getLong("n")))
                .list();
        return counts;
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

    @Override
    public Optional<ReviewCase> find(UUID caseId) {
        return jdbc.sql("select * from review_case where id = ?")
                .param(caseId)
                .query(JdbcCaseStore::toCase)
                .optional();
    }

    @Override
    public boolean updateStatus(ReviewCase c) {
        boolean closed = c.status() == CaseStatus.CLEARED || c.status() == CaseStatus.REPORT_DRAFTED;
        return jdbc.sql("update review_case set status = ?, version = version + 1,"
                                + " closed_at = case when ? then now() else null end"
                                + " where id = ? and version = ?")
                        .params(c.status().name(), closed, c.id(), c.version())
                        .update()
                == 1;
    }

    @Override
    public void saveReportDraft(UUID caseId, ReportDraft d) {
        jdbc.sql("insert into case_report_draft (case_id, text, updated_by, updated_at) values (?, ?, ?, ?)"
                        + " on conflict (case_id) do update set text = excluded.text,"
                        + " updated_by = excluded.updated_by, updated_at = excluded.updated_at")
                .params(caseId, d.text(), d.updatedBy(), ts(d.updatedAt()))
                .update();
    }

    @Override
    public Optional<ReportDraft> reportDraft(UUID caseId) {
        return jdbc.sql("select text, updated_by, updated_at from case_report_draft where case_id = ?")
                .param(caseId)
                .query((rs, n) -> new ReportDraft(
                        rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()))
                .optional();
    }

    @Override
    public void saveAction(CaseAction a) {
        jdbc.sql("insert into case_action (id, case_id, action, actor, comment, risky, at)"
                        + " values (?, ?, ?, ?, ?, ?, ?)")
                .params(a.id(), a.caseId(), a.kind().name(), a.actor(), a.comment(), a.risky(), ts(a.at()))
                .update();
    }

    @Override
    public void saveApproval(Approval a) {
        jdbc.sql("insert into approval (id, case_id, case_action_id, proposed, maker, requested_at)"
                        + " values (?, ?, ?, ?, ?, ?)")
                .params(a.id(), a.caseId(), a.actionId(), a.proposed().name(), a.maker(), ts(a.requestedAt()))
                .update();
    }

    @Override
    public Optional<Approval> findApproval(UUID approvalId) {
        return jdbc.sql("select * from approval where id = ?")
                .param(approvalId)
                .query(JdbcCaseStore::toApproval)
                .optional();
    }

    @Override
    public boolean saveDecision(Approval decided) {
        Approval.Decision d = decided.decision().orElseThrow();
        return jdbc.sql("update approval set checker = ?, result = ?, comment = ?, decided_at = ?"
                                + " where id = ? and result is null")
                        .params(d.checker(), d.result().name(), d.comment(), ts(d.at()), decided.id())
                        .update()
                == 1;
    }

    @Override
    public List<PendingApproval> pendingApprovals() {
        List<Approval> pending = jdbc.sql("select * from approval where result is null order by requested_at")
                .query(JdbcCaseStore::toApproval)
                .list();
        return pending.stream()
                .map(a -> new PendingApproval(
                        a,
                        find(a.caseId()).orElseThrow(),
                        jdbc.sql("select comment from case_action where id = ?")
                                .param(a.actionId())
                                .query(String.class)
                                .single()))
                .toList();
    }

    @Override
    public List<CaseAction> actions(UUID caseId) {
        return jdbc.sql("select * from case_action where case_id = ? order by at, id")
                .param(caseId)
                .query((rs, row) -> new CaseAction(
                        rs.getObject("id", UUID.class),
                        rs.getObject("case_id", UUID.class),
                        CaseAction.Kind.valueOf(rs.getString("action")),
                        rs.getString("actor"),
                        rs.getString("comment"),
                        rs.getBoolean("risky"),
                        rs.getTimestamp("at").toInstant()))
                .list();
    }

    @Override
    public List<Approval> approvals(UUID caseId) {
        return jdbc.sql("select * from approval where case_id = ? order by requested_at, id")
                .param(caseId)
                .query(JdbcCaseStore::toApproval)
                .list();
    }

    private static Timestamp ts(java.time.Instant at) {
        return Timestamp.from(at.truncatedTo(ChronoUnit.MICROS));
    }

    private static ReviewCase toCase(ResultSet rs, int row) throws SQLException {
        Array reasons = rs.getArray("hold_reasons");
        return new ReviewCase(
                rs.getObject("id", UUID.class),
                Optional.ofNullable(rs.getObject("decision_id", UUID.class)),
                listMatch(rs.getString("list_version"), rs.getString("list_entry_ref"), rs.getString("list_party")),
                rs.getObject("payment_id", UUID.class),
                CaseStatus.valueOf(rs.getString("status")),
                rs.getBigDecimal("risk_score"),
                Arrays.asList((String[]) reasons.getArray()),
                rs.getTimestamp("opened_at").toInstant(),
                rs.getInt("version"));
    }

    private static Optional<ReviewCase.ListMatch> listMatch(String version, String entryRef, String party) {
        return version == null ? Optional.empty() : Optional.of(new ReviewCase.ListMatch(version, entryRef, party));
    }

    private static Approval toApproval(ResultSet rs, int row) throws SQLException {
        String result = rs.getString("result");
        Optional<Approval.Decision> decision = result == null
                ? Optional.empty()
                : Optional.of(new Approval.Decision(
                        rs.getString("checker"),
                        Approval.Result.valueOf(result),
                        rs.getString("comment"),
                        rs.getTimestamp("decided_at").toInstant()));
        return new Approval(
                rs.getObject("id", UUID.class),
                rs.getObject("case_id", UUID.class),
                rs.getObject("case_action_id", UUID.class),
                CaseAction.Kind.valueOf(rs.getString("proposed")),
                rs.getString("maker"),
                rs.getTimestamp("requested_at").toInstant(),
                decision);
    }
}
