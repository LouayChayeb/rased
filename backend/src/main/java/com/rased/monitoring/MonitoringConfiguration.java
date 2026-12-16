package com.rased.monitoring;

import com.rased.monitoring.adapter.out.HttpAnomalyScorer;
import com.rased.monitoring.adapter.out.MonitoringProperties;
import com.rased.monitoring.adapter.out.RedisCounterStore;
import com.rased.monitoring.adapter.out.YamlRuleSet;
import com.rased.monitoring.application.MonitoringService;
import com.rased.monitoring.domain.RuleSet;
import com.rased.monitoring.port.AnomalyScorer;
import com.rased.monitoring.port.CounterStore;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Optional;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MonitoringProperties.class)
class MonitoringConfiguration {

    /** The rule file in use, {@code rased.monitoring.rules} (default {@code rules-v1}). */
    @Bean
    RuleSet ruleSet(MonitoringProperties properties) {
        return YamlRuleSet.load(properties.rules());
    }

    @Bean
    CounterStore counterStore(StringRedisTemplate redis) {
        return new RedisCounterStore(redis);
    }

    @Bean
    MonitoringService monitoringService(
            RuleSet rules,
            CounterStore counters,
            MonitoringProperties properties,
            JsonMapper json,
            MeterRegistry meters) {
        MonitoringProperties.Anomaly a = properties.anomaly();
        Optional<AnomalyScorer> anomaly =
                a.enabled() ? Optional.of(new HttpAnomalyScorer(a.url(), a.timeout(), json)) : Optional.empty();
        return new MonitoringService(rules, counters, anomaly, a.holdAt(), meters);
    }

    /**
     * Before readiness turns UP, like the candidate search (see ScreeningConfiguration): opens the
     * Redis connection (lazy otherwise, and the first counter call would miss its 100 ms limit) and
     * calls the anomaly model once. Failures are ignored; the payment path stays fail closed.
     */
    @Bean
    ApplicationListener<ApplicationReadyEvent> monitoringWarmUp(
            MonitoringService monitoring, StringRedisTemplate redis) {
        return event -> {
            try {
                redis.hasKey("rased:warmup");
            } catch (RuntimeException e) {
                // Redis down: counters fail closed on real payments
            }
            monitoring.warmUp();
        };
    }
}
