package com.rased.monitoring.domain;

import com.rased.monitoring.api.MonitoringResult.RuleHit;
import com.rased.monitoring.api.PaymentActivity;
import java.util.Optional;
import java.util.Set;

/**
 * New high-risk country (FR-MON-03, AC-US-18.3): a customer's first payment to a country on the
 * high-risk list. Later payments to the same country don't fire again: the first one was reviewed.
 *
 * @param countries ISO 3166 alpha-2 codes, from the rule file
 */
public record NewHighRiskCountryRule(Set<String> countries) implements Rule {

    public static final String CODE = "NEW_HIGH_RISK_COUNTRY";

    public NewHighRiskCountryRule {
        countries = Set.copyOf(countries);
    }

    @Override
    public Optional<RuleHit> evaluate(PaymentActivity payment, CustomerHistory history) {
        if (history.firstPaymentToCountry() && countries.contains(payment.creditorCountry())) {
            return Optional.of(new RuleHit(
                    CODE,
                    "first payment from this customer to " + payment.creditorCountry() + ", a high-risk country"));
        }
        return Optional.empty();
    }
}
