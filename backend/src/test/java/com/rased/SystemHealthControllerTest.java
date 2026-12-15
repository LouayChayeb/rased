package com.rased;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.CompositeHealthContributor;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthContributor;
import org.springframework.boot.health.contributor.HealthContributors;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.registry.HealthContributorRegistry;

class SystemHealthControllerTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-15T10:00:00Z"), ZoneOffset.UTC);

    static HealthContributorRegistry registry(Map<String, HealthContributor> map) {
        return new HealthContributorRegistry() {
            @Override
            public void registerContributor(String name, HealthContributor c) {
                map.put(name, c);
            }

            @Override
            public HealthContributor unregisterContributor(String name) {
                return map.remove(name);
            }

            @Override
            public HealthContributor getContributor(String name) {
                return map.get(name);
            }

            @Override
            public Stream<HealthContributors.Entry> stream() {
                return map.entrySet().stream().map(e -> new HealthContributors.Entry(e.getKey(), e.getValue()));
            }
        };
    }

    @Test
    void listsEveryCheckSortedAndReportsTheWorstStatus() {
        Map<String, HealthContributor> map = new LinkedHashMap<>();
        map.put("redis", (HealthIndicator)
                () -> Health.up().withDetail("host", "secret").build());
        map.put("db", (HealthIndicator) () -> Health.up().build());
        map.put("search", CompositeHealthContributor.fromMap(Map.of("lists", (HealthIndicator)
                () -> Health.down().build())));

        var view = new SystemHealthController(registry(map), CLOCK).health();

        assertThat(view.status()).isEqualTo("DOWN");
        assertThat(view.checkedAt()).isEqualTo(CLOCK.instant());
        assertThat(view.components())
                .extracting(SystemHealthController.Component::name, SystemHealthController.Component::status)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("db", "UP"),
                        org.assertj.core.groups.Tuple.tuple("redis", "UP"),
                        org.assertj.core.groups.Tuple.tuple("search/lists", "DOWN"));
    }

    @Test
    void aCheckThatThrowsCountsAsDown() {
        Map<String, HealthContributor> map = new LinkedHashMap<>();
        map.put("anomaly", (HealthIndicator) () -> {
            throw new IllegalStateException("boom");
        });

        var view = new SystemHealthController(registry(map), CLOCK).health();

        assertThat(view.status()).isEqualTo("DOWN");
        assertThat(view.components().getFirst().status()).isEqualTo("DOWN");
    }

    @Test
    void allUpIsUp() {
        Map<String, HealthContributor> map = new LinkedHashMap<>();
        map.put("db", (HealthIndicator) () -> Health.up().build());

        assertThat(new SystemHealthController(registry(map), CLOCK).health().status())
                .isEqualTo("UP");
    }
}
