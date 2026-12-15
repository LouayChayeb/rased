package com.rased.monitoring.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.monitoring.adapter.out.YamlRuleSet;
import com.rased.monitoring.api.MonitoringResult;
import com.rased.monitoring.api.PaymentActivity;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The behaviour rules of {@code rules-v1.yaml} against hand-made histories (TC-19). */
class RuleSetTest {

    private static final RuleSet RULES = YamlRuleSet.load("rules-v1");
    private static final Instant T0 = Instant.parse("2026-03-03T09:00:00Z");

    /** The customer's payments so far, oldest first; each evaluation adds the current one. */
    private final List<RecordedPayment> past = new ArrayList<>();

    private final Set<String> countriesSeen = new java.util.HashSet<>();

    private MonitoringResult pay(String amount, String currency, String country, Instant at) {
        var payment =
                new PaymentActivity(UUID.randomUUID(), "customer:C-1", new BigDecimal(amount), currency, country, at);
        past.add(new RecordedPayment(payment.paymentId(), payment.amount(), currency, at));
        boolean first = countriesSeen.add(country);
        return RULES.evaluate(payment, new CustomerHistory(past, first));
    }

    private static List<String> rules(MonitoringResult r) {
        return r.hits().stream().map(MonitoringResult.RuleHit::rule).toList();
    }

    @Test
    void fivePaymentsOf4900WithinAnHour_areStructuring() { // AC-US-18.1
        MonitoringResult last = null;
        for (int i = 0; i < 5; i++) {
            last = pay("4900", "TND", "TN", T0.plus(Duration.ofMinutes(10L * i)));
        }
        assertThat(rules(last)).containsExactly("STRUCTURING");
        assertThat(last.hits().getFirst().detail())
                .isEqualTo("5 payments between 4,500 and 5,000 TND within 60 minutes, just under the 5,000 TND limit");
        assertThat(last.rulesVersion()).isEqualTo("rules-v1");
    }

    @Test
    void structuring_firesFromTheThirdPaymentInTheBand() {
        assertThat(rules(pay("4900", "TND", "TN", T0))).isEmpty();
        assertThat(rules(pay("4750.500", "TND", "TN", T0.plusSeconds(60)))).isEmpty();
        assertThat(rules(pay("4999.999", "TND", "TN", T0.plusSeconds(120)))).containsExactly("STRUCTURING");
    }

    @Test
    void structuring_ignoresPaymentsOutsideTheBandTheWindowOrTheCurrency() {
        pay("5000", "TND", "TN", T0); // at the limit: reported anyway, not structuring
        pay("4400", "TND", "TN", T0.plusSeconds(60)); // below the band
        pay("4900", "EUR", "TN", T0.plusSeconds(120)); // another currency
        pay("4900", "TND", "TN", T0.minus(Duration.ofMinutes(61))); // outside the window
        pay("4900", "TND", "TN", T0.plusSeconds(180));
        assertThat(rules(pay("4900", "TND", "TN", T0.plusSeconds(240)))).isEmpty();
    }

    @Test
    void elevenPaymentsWithinAnHour_isVelocity() { // AC-US-18.2
        for (int i = 0; i < 10; i++) {
            assertThat(rules(pay("100", "TND", "TN", T0.plus(Duration.ofMinutes(5L * i)))))
                    .isEmpty();
        }
        MonitoringResult eleventh = pay("100", "TND", "TN", T0.plus(Duration.ofMinutes(55)));
        assertThat(rules(eleventh)).containsExactly("VELOCITY");
        assertThat(eleventh.hits().getFirst().detail()).isEqualTo("11 payments within 60 minutes (limit 10)");
    }

    @Test
    void moreThan50000TndInADay_isVelocity() { // AC-US-18.2
        pay("30000", "TND", "TN", T0);
        MonitoringResult second = pay("20000.001", "TND", "TN", T0.plus(Duration.ofHours(23)));
        assertThat(rules(second)).containsExactly("VELOCITY");
        assertThat(second.hits().getFirst().detail())
                .isEqualTo("50,000.001 TND in total within 24 hours (limit 50,000)");
    }

    @Test
    void theDayWindowSlides() {
        pay("30000", "TND", "TN", T0);
        assertThat(rules(pay("30000", "TND", "TN", T0.plus(Duration.ofHours(24)))))
                .isEmpty();
    }

    @Test
    void firstPaymentToAHighRiskCountry_only() { // AC-US-18.3
        MonitoringResult first = pay("200", "TND", "IR", T0);
        assertThat(rules(first)).containsExactly("NEW_HIGH_RISK_COUNTRY");
        assertThat(first.hits().getFirst().detail())
                .isEqualTo("first payment from this customer to IR, a high-risk country");
        assertThat(rules(pay("200", "TND", "IR", T0.plus(Duration.ofDays(2))))).isEmpty();
        assertThat(rules(pay("200", "TND", "FR", T0.plus(Duration.ofDays(3))))).isEmpty();
    }

    @Test
    void severalRulesCanFireTogether_inAFixedOrder() {
        for (int i = 0; i < 10; i++) {
            pay("4900", "TND", "TN", T0.plus(Duration.ofMinutes(i)));
        }
        assertThat(rules(pay("4900", "TND", "KP", T0.plus(Duration.ofMinutes(10)))))
                .containsExactly("VELOCITY", "STRUCTURING", "NEW_HIGH_RISK_COUNTRY");
    }

    @Test
    void lookback_coversTheLongestWindow() {
        assertThat(RULES.lookback()).isEqualTo(Duration.ofHours(24));
    }
}
