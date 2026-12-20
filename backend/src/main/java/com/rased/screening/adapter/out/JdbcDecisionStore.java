package com.rased.screening.adapter.out;

import com.rased.screening.api.DecisionQuery;
import com.rased.screening.api.DecisionStats;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.RuleHitDetails;
import com.rased.screening.api.ScreeningResult;
import com.rased.screening.domain.Adjustment;
import com.rased.screening.domain.Decision;
import com.rased.screening.domain.Evidence;
import com.rased.screening.domain.Matcher;
import com.rased.screening.domain.NameHit;
import com.rased.screening.port.DecisionStore;
import com.rased.shared.Ids;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** PostgreSQL storage for decisions (tables from V4__screening_decisions.sql). */
@Repository
public class JdbcDecisionStore implements DecisionStore {

    /** Kafka topic for decisions (API_SPECIFICATION, Kafka topics). */
    public static final String DECISIONS_TOPIC = "screening.decisions";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcDecisionStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    @Transactional
    public boolean save(UUID decisionId, UUID paymentId, Decision decision, Instant decidedAt) {
        List<String> reasons = switch (decision) {
            case Decision.Pass p -> List.of();
            case Decision.Hold h -> h.reasons().stream().map(Enum::name).toList();
        };
        String outcome = decision instanceof Decision.Hold ? "HOLD" : "PASS";
        int inserted = jdbc.sql("insert into screening_decision (id, payment_id, outcome, hold_reasons, list_versions,"
                        + " rule_version, model_version, monitoring_version, risk_score, decided_at)"
                        + " values (?, ?, ?, ?::text[], ?::text[], ?, ?, ?, ?, ?)"
                        + " on conflict (payment_id) do nothing")
                .params(
                        decisionId,
                        paymentId,
                        outcome,
                        textArray(reasons),
                        textArray(decision.versions().lists().stream()
                                .map(Object::toString)
                                .toList()),
                        decision.versions().rules(),
                        decision.versions().model(),
                        decision.versions().monitoring(),
                        decision.riskScore(),
                        Timestamp.from(decidedAt))
                .update();
        if (inserted == 0) {
            return false;
        }
        // Same transaction as the decision (outbox pattern, ADR-0008).
        jdbc.sql("insert into outbox_event (id, topic, event_key, payload, created_at)"
                        + " values (?, ?, ?, ?::json, ?)")
                .params(
                        Ids.newId(),
                        DECISIONS_TOPIC,
                        paymentId.toString(),
                        json.writeValueAsString(event(decisionId, paymentId, outcome, reasons, decision, decidedAt)),
                        Timestamp.from(decidedAt))
                .update();

        List<Evidence.PartyHit> hits = decision.evidence().nameHits();
        for (int i = 0; i < hits.size(); i++) {
            NameHit hit = hits.get(i).hit();
            jdbc.sql("insert into decision_evidence (id, decision_id, position, party, list_version,"
                            + " list_entry_ref, matched_name, matched_tokens, matcher_scores, name_score,"
                            + " adjustments, final_score, hit)"
                            + " values (?, ?, ?, ?, ?, ?, ?, ?::text[], ?::jsonb, ?, ?::jsonb, ?, ?)")
                    .params(
                            Ids.newId(),
                            decisionId,
                            i,
                            hits.get(i).party().name(),
                            hit.listVersion().toString(),
                            hit.entryRef(),
                            hit.matchedName(),
                            textArray(List.copyOf(new TreeSet<>(hit.matchedTokens()))),
                            json.writeValueAsString(scores(hit.matcherScores())),
                            hit.nameScore(),
                            json.writeValueAsString(adjustments(hit.adjustments())),
                            hit.finalScore(),
                            hit.hit())
                    .update();
        }
        List<Evidence.RuleHit> rules = decision.evidence().ruleHits();
        for (int i = 0; i < rules.size(); i++) {
            jdbc.sql("insert into decision_rule_hit (decision_id, position, rule, detail) values (?, ?, ?, ?)")
                    .params(
                            decisionId,
                            i,
                            rules.get(i).reason().name(),
                            rules.get(i).detail())
                    .update();
        }
        return true;
    }

    @Override
    public List<RuleHitDetails> ruleHitsForPayment(UUID paymentId) {
        return jdbc.sql("select r.rule, r.detail from decision_rule_hit r"
                        + " join screening_decision d on d.id = r.decision_id"
                        + " where d.payment_id = ? order by r.position")
                .param(paymentId)
                .query((rs, row) -> new RuleHitDetails(rs.getString("rule"), rs.getString("detail")))
                .list();
    }

    @Override
    public Optional<ScreeningResult> findByPayment(UUID paymentId) {
        return jdbc.sql("select id, payment_id, outcome, hold_reasons, risk_score, list_versions, rule_version,"
                        + " model_version, monitoring_version, decided_at from screening_decision where payment_id = ?")
                .param(paymentId)
                .query(JdbcDecisionStore::toResult)
                .optional();
    }

    @Override
    public Optional<ScreeningResult> findByDecision(UUID decisionId) {
        return jdbc.sql("select id, payment_id, outcome, hold_reasons, risk_score, list_versions, rule_version,"
                        + " model_version, monitoring_version, decided_at from screening_decision where id = ?")
                .param(decisionId)
                .query(JdbcDecisionStore::toResult)
                .optional();
    }

    @Override
    public DecisionQuery.Page find(DecisionQuery query) {
        var where = new StringBuilder(" where true");
        var params = new ArrayList<Object>();
        query.outcome().ifPresent(o -> {
            where.append(" and outcome = ?");
            params.add(o.name());
        });
        query.from().ifPresent(t -> {
            where.append(" and decided_at >= ?");
            params.add(Timestamp.from(t));
        });
        query.to().ifPresent(t -> {
            where.append(" and decided_at < ?");
            params.add(Timestamp.from(t));
        });
        query.paymentIds().ifPresent(ids -> {
            where.append(" and payment_id = any(?::uuid[])");
            params.add(textArray(ids.stream().map(UUID::toString).toList()));
        });
        long total = jdbc.sql("select count(*) from screening_decision" + where)
                .params(params)
                .query(Long.class)
                .single();
        var pageParams = new ArrayList<>(params);
        pageParams.add(query.size());
        pageParams.add((long) query.page() * query.size());
        List<ScreeningResult> items = jdbc.sql(
                        "select id, payment_id, outcome, hold_reasons, risk_score, list_versions,"
                                + " rule_version, model_version, monitoring_version, decided_at from screening_decision"
                                + where
                                + " order by decided_at desc, id limit ? offset ?")
                .params(pageParams)
                .query(JdbcDecisionStore::toResult)
                .list();
        return new DecisionQuery.Page(items, total);
    }

    @Override
    public DecisionStats stats(Instant from, Instant to) {
        Timestamp f = Timestamp.from(from);
        Timestamp t = Timestamp.from(to);
        String window = " from screening_decision where decided_at >= ? and decided_at < ?";
        var byOutcome = new HashMap<String, Long>();
        jdbc.sql("select outcome, count(*) as n" + window + " group by outcome")
                .params(f, t)
                .query((rs, row) -> byOutcome.put(rs.getString("outcome"), rs.getLong("n")))
                .list();
        var reasons = new TreeMap<String, Long>();
        jdbc.sql("select r, count(*) as n from screening_decision, unnest(hold_reasons) r"
                        + " where decided_at >= ? and decided_at < ? group by r")
                .params(f, t)
                .query((rs, row) -> reasons.put(rs.getString("r"), rs.getLong("n")))
                .list();
        // hours in UTC, whatever the session time zone
        var hours = new HashMap<Instant, long[]>();
        jdbc.sql("select date_trunc('hour', decided_at at time zone 'UTC') as h, outcome, count(*) as n"
                        + window
                        + " group by 1, 2")
                .params(f, t)
                .query((rs, row) -> {
                    Instant h = rs.getTimestamp("h").toLocalDateTime().toInstant(ZoneOffset.UTC);
                    hours.computeIfAbsent(h, k -> new long[2])[
                                    rs.getString("outcome").equals("HOLD") ? 1 : 0] +=
                            rs.getLong("n");
                    return h;
                })
                .list();
        var hourly = new ArrayList<DecisionStats.Hour>();
        for (Instant h = from.truncatedTo(ChronoUnit.HOURS); h.isBefore(to); h = h.plus(Duration.ofHours(1))) {
            long[] n = hours.getOrDefault(h, new long[2]);
            hourly.add(new DecisionStats.Hour(h, n[0], n[1]));
        }
        long[] bins = new long[10];
        jdbc.sql("select least(floor(risk_score * 10), 9)::int as b, count(*) as n" + window + " group by 1")
                .params(f, t)
                .query((rs, row) -> bins[rs.getInt("b")] += rs.getLong("n"))
                .list();
        return new DecisionStats(
                byOutcome.getOrDefault("PASS", 0L),
                byOutcome.getOrDefault("HOLD", 0L),
                reasons,
                hourly,
                Arrays.stream(bins).boxed().toList());
    }

    @Override
    public List<EvidenceDetails> evidenceForPayment(UUID paymentId) {
        return jdbc.sql("select e.party, e.list_version, e.list_entry_ref, e.matched_name, e.matched_tokens,"
                        + " e.matcher_scores::text as matcher_scores, e.name_score, e.adjustments::text as adjustments,"
                        + " e.final_score, e.hit from decision_evidence e"
                        + " join screening_decision d on d.id = e.decision_id"
                        + " where d.payment_id = ? order by e.position")
                .param(paymentId)
                .query(this::toEvidence)
                .list();
    }

    private EvidenceDetails toEvidence(ResultSet rs, int row) throws SQLException {
        var scores = new TreeMap<String, BigDecimal>();
        json.readTree(rs.getString("matcher_scores"))
                .properties()
                .forEach(e -> scores.put(e.getKey(), e.getValue().decimalValue()));
        var adjustments = new ArrayList<EvidenceDetails.AdjustmentDetails>();
        for (var a : json.readTree(rs.getString("adjustments"))) {
            adjustments.add(new EvidenceDetails.AdjustmentDetails(
                    a.get("kind").asString(),
                    a.get("delta").decimalValue(),
                    a.get("detail").asString()));
        }
        return new EvidenceDetails(
                rs.getString("party"),
                rs.getString("list_version"),
                rs.getString("list_entry_ref"),
                rs.getString("matched_name"),
                strings(rs.getArray("matched_tokens")),
                scores,
                rs.getBigDecimal("name_score"),
                adjustments,
                rs.getBigDecimal("final_score"),
                rs.getBoolean("hit"));
    }

    private static ScreeningResult toResult(ResultSet rs, int row) throws SQLException {
        return new ScreeningResult(
                rs.getObject("id", UUID.class),
                rs.getObject("payment_id", UUID.class),
                ScreeningResult.Outcome.valueOf(rs.getString("outcome")),
                strings(rs.getArray("hold_reasons")),
                rs.getBigDecimal("risk_score"),
                strings(rs.getArray("list_versions")),
                rs.getString("rule_version"),
                rs.getString("model_version"),
                rs.getString("monitoring_version"),
                rs.getTimestamp("decided_at").toInstant());
    }

    /**
     * The {@code screening.decisions} event: same fields as the 200 answer of {@code POST
     * /api/v1/payments}, plus an event id so consumers can drop duplicates (at-least-once).
     */
    private static Map<String, Object> event(
            UUID decisionId,
            UUID paymentId,
            String outcome,
            List<String> reasons,
            Decision decision,
            Instant decidedAt) {
        var versions = new LinkedHashMap<String, Object>();
        versions.put(
                "lists",
                decision.versions().lists().stream().map(Object::toString).toList());
        versions.put("rules", decision.versions().rules());
        versions.put("model", decision.versions().model());
        versions.put("monitoring", decision.versions().monitoring());
        var event = new LinkedHashMap<String, Object>();
        event.put("eventId", decisionId.toString());
        event.put("paymentId", paymentId.toString());
        event.put("decisionId", decisionId.toString());
        event.put("outcome", outcome);
        event.put("holdReasons", reasons);
        event.put(
                "riskScore",
                decision.riskScore().setScale(4, RoundingMode.HALF_UP).toPlainString());
        event.put("versions", versions);
        event.put("decidedAt", decidedAt.toString());
        return event;
    }

    private static Map<String, Object> scores(Map<Matcher, BigDecimal> scores) {
        var ordered = new TreeMap<String, Object>();
        scores.forEach((m, v) -> ordered.put(m.name(), v));
        return ordered;
    }

    private static List<Map<String, Object>> adjustments(List<Adjustment> adjustments) {
        var list = new ArrayList<Map<String, Object>>();
        for (Adjustment a : adjustments) {
            var m = new LinkedHashMap<String, Object>();
            m.put("kind", a.kind().name());
            m.put("delta", a.delta());
            m.put("detail", a.detail());
            list.add(m);
        }
        return list;
    }

    /** PostgreSQL array literal, e.g. {@code {"OFAC_SDN#3","UN_CONSOLIDATED#5"}}. */
    static String textArray(List<String> values) {
        var sb = new StringBuilder("{");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append('"')
                    .append(values.get(i).replace("\\", "\\\\").replace("\"", "\\\""))
                    .append('"');
        }
        return sb.append('}').toString();
    }

    private static List<String> strings(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        return List.of((String[]) array.getArray());
    }
}
