package com.rased.screening.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.PostgresTestcontainer;
import com.rased.screening.api.ScreeningResult;
import com.rased.screening.domain.Adjustment;
import com.rased.screening.domain.Decision;
import com.rased.screening.domain.Evidence;
import com.rased.screening.domain.HoldReason;
import com.rased.screening.domain.Matcher;
import com.rased.screening.domain.NameHit;
import com.rased.screening.domain.PartyRole;
import com.rased.screening.domain.Versions;
import com.rased.shared.ListVersionId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/** TC-12 against PostgreSQL: a decision is stored with its evidence and versions, and never changes. */
@SpringBootTest
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class JdbcDecisionStoreIT {

    private static final ListVersionId OFAC = new ListVersionId("OFAC_SDN", 3);
    private static final ListVersionId UN = new ListVersionId("UN_CONSOLIDATED", 118);

    @Autowired
    JdbcDecisionStore store;

    @Autowired
    JdbcClient jdbc;

    private static Decision.Hold hold() {
        var hit = new NameHit(
                OFAC,
                "900001",
                "BIN ali mohamed testman",
                Set.of("muhammad", "aly", "testman"),
                Map.of(
                        Matcher.EXACT_ALIAS, new BigDecimal("0.0000"),
                        Matcher.TOKEN_SET, new BigDecimal("0.3333"),
                        Matcher.JARO_WINKLER, new BigDecimal("0.8900"),
                        Matcher.PHONETIC, new BigDecimal("1.0000")),
                new BigDecimal("0.9340"),
                List.of(new Adjustment(
                        Adjustment.Kind.BIRTH_YEAR_DIFFERS, new BigDecimal("-0.1500"), "birth years differ by 20")),
                new BigDecimal("0.7840"),
                true);
        return new Decision.Hold(
                List.of(HoldReason.SANCTIONS_MATCH),
                new Evidence(List.of(new Evidence.PartyHit(PartyRole.CREDITOR, hit))),
                new Versions(List.of(OFAC, UN), "thresholds-v2", Versions.NO_MODEL, "rules-v1"),
                new BigDecimal("0.7840"));
    }

    @Test
    void savedDecision_readsBack_withVersions() { // AC-US-10.1
        UUID decisionId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Instant at = Instant.parse("2026-03-03T09:15:00.120Z");

        assertThat(store.save(decisionId, paymentId, hold(), at)).isTrue();

        ScreeningResult r = store.findByPayment(paymentId).orElseThrow();
        assertThat(r.decisionId()).isEqualTo(decisionId);
        assertThat(r.outcome()).isEqualTo(ScreeningResult.Outcome.HOLD);
        assertThat(r.holdReasons()).containsExactly("SANCTIONS_MATCH");
        assertThat(r.listVersions()).containsExactly("OFAC_SDN#3", "UN_CONSOLIDATED#118");
        assertThat(r.ruleVersion()).isEqualTo("thresholds-v2");
        assertThat(r.modelVersion()).isEqualTo("none");
        assertThat(r.riskScore()).isEqualByComparingTo("0.784");
        assertThat(r.decidedAt()).isEqualTo(at);
    }

    @Test
    void evidence_storesEveryMatcherScoreAndAdjustment() { // AC-US-09.1
        UUID decisionId = UUID.randomUUID();
        store.save(decisionId, UUID.randomUUID(), hold(), Instant.now());

        Map<String, Object> row = jdbc.sql("select party, list_version, list_entry_ref, matched_tokens::text as tokens,"
                        + " matcher_scores->>'PHONETIC' as phonetic, adjustments->0->>'kind' as adj, final_score, hit"
                        + " from decision_evidence where decision_id = ?")
                .param(decisionId)
                .query()
                .singleRow();
        assertThat(row)
                .containsEntry("party", "CREDITOR")
                .containsEntry("list_version", "OFAC_SDN#3")
                .containsEntry("list_entry_ref", "900001")
                .containsEntry("tokens", "{aly,muhammad,testman}")
                .containsEntry("phonetic", "1.0000")
                .containsEntry("adj", "BIRTH_YEAR_DIFFERS")
                .containsEntry("hit", true);
        assertThat((BigDecimal) row.get("final_score")).isEqualByComparingTo("0.784");
    }

    @Test
    void decisions_areImmutable_andOnePerPayment() {
        UUID decisionId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        store.save(decisionId, paymentId, hold(), Instant.now());

        assertThatThrownBy(() -> jdbc.sql(
                                "update screening_decision set outcome = 'PASS', hold_reasons = '{}'" + " where id = ?")
                        .param(decisionId)
                        .update())
                .hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.sql("delete from decision_evidence where decision_id = ?")
                        .param(decisionId)
                        .update())
                .hasMessageContaining("immutable");
        assertThat(store.save(UUID.randomUUID(), paymentId, hold(), Instant.now()))
                .as("a second decision for the same payment is not stored")
                .isFalse();
        assertThat(store.findByPayment(paymentId).orElseThrow().decisionId()).isEqualTo(decisionId);
    }
}
