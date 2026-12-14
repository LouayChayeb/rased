package com.rased.monitoring.domain;

import com.rased.monitoring.api.MonitoringResult.RuleHit;
import com.rased.monitoring.api.PaymentActivity;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Optional;

/** One behaviour rule. Pure: the same payment and history always give the same answer. */
public sealed interface Rule permits VelocityRule, StructuringRule, NewHighRiskCountryRule {

    Optional<RuleHit> evaluate(PaymentActivity payment, CustomerHistory history);

    /** "4,900" or "4,999.999": grouping, no trailing zeros, the same on every machine. */
    static String amount(BigDecimal value) {
        var format = new DecimalFormat("#,##0.###", DecimalFormatSymbols.getInstance(Locale.ROOT));
        return format.format(value);
    }
}
