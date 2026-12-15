package com.rased.monitoring.adapter.out;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code rased.monitoring.*}.
 *
 * @param rules the rule file in use, e.g. {@code rules-v1}
 * @param anomaly the anomaly model (US-19)
 */
@ConfigurationProperties("rased.monitoring")
public record MonitoringProperties(String rules, Anomaly anomaly) {

    /**
     * @param enabled off until the evaluation report shows the model adds catches (AC-US-19.2)
     * @param url the anomaly service
     * @param timeout per call; slower means the payment is held
     * @param holdAt a score at or above this holds the payment with {@code ANOMALY}
     */
    public record Anomaly(boolean enabled, URI url, Duration timeout, BigDecimal holdAt) {}
}
