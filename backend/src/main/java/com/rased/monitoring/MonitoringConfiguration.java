package com.rased.monitoring;

import com.rased.monitoring.adapter.out.RedisCounterStore;
import com.rased.monitoring.adapter.out.YamlRuleSet;
import com.rased.monitoring.domain.RuleSet;
import com.rased.monitoring.port.CounterStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration(proxyBeanMethods = false)
class MonitoringConfiguration {

    /** The rule file in use, {@code rased.monitoring.rules} (default {@code rules-v1}). */
    @Bean
    RuleSet ruleSet(@Value("${rased.monitoring.rules}") String version) {
        return YamlRuleSet.load(version);
    }

    @Bean
    CounterStore counterStore(StringRedisTemplate redis) {
        return new RedisCounterStore(redis);
    }
}
