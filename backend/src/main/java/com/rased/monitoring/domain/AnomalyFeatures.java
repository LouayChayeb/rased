package com.rased.monitoring.domain;

import com.rased.monitoring.api.PaymentActivity;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The anomaly model's features for one payment. The definitions are the contract with the Python
 * service and must stay identical to {@code ml/rased_ml/features.py}; change both together, with a
 * new model version.
 */
public final class AnomalyFeatures {

    static final int MIN_HISTORY = 3;
    static final BigDecimal NEAR_LIMIT_FROM = new BigDecimal("4500");
    static final BigDecimal NEAR_LIMIT_TO = new BigDecimal("5000");

    private AnomalyFeatures() {}

    /** Feature name to value, in the model's order. */
    public static Map<String, Double> of(PaymentActivity payment, CustomerHistory history) {
        double logAmount = Math.log(payment.amount().doubleValue());
        double usual =
                history.priorCount() >= MIN_HISTORY ? logAmount - history.priorSumLog() / history.priorCount() : 0.0;
        long nearLimit = history.within(Duration.ofHours(6), payment.at()).stream()
                .filter(p -> "TND".equals(p.currency())
                        && p.amount().compareTo(NEAR_LIMIT_FROM) >= 0
                        && p.amount().compareTo(NEAR_LIMIT_TO) < 0)
                .count();
        var features = new LinkedHashMap<String, Double>();
        features.put("logAmount", logAmount);
        features.put("amountVsUsual", usual);
        features.put("isNight", payment.at().atOffset(ZoneOffset.UTC).getHour() < 5 ? 1.0 : 0.0);
        features.put("txCount1h", (double)
                history.within(Duration.ofHours(1), payment.at()).size());
        features.put("txCount24h", (double)
                history.within(Duration.ofHours(24), payment.at()).size());
        features.put("nearLimitCount6h", (double) nearLimit);
        features.put("newCountry", history.firstPaymentToCountry() ? 1.0 : 0.0);
        return features;
    }
}
