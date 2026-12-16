package com.rased;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.health.contributor.CompositeHealthContributor;
import org.springframework.boot.health.contributor.HealthContributor;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The state of every dependency, for the admin System Monitoring screen: each health check
 * Spring knows (database, Redis, Kafka, search, the anomaly model, ...) with its status and how
 * long it took to answer. Only names and statuses: no hosts, versions or error texts, which the
 * public /actuator/health also keeps hidden.
 */
@RestController
class SystemHealthController {

    private final HealthContributorRegistry registry;
    private final Clock clock;

    SystemHealthController(HealthContributorRegistry registry, Clock clock) {
        this.registry = registry;
        this.clock = clock;
    }

    record Component(String name, String status, long millis) {}

    record View(String status, Instant checkedAt, List<Component> components) {}

    @GetMapping("/api/v1/system/health")
    View health() {
        List<Component> out = new ArrayList<>();
        registry.stream().forEach(e -> collect(e.name(), e.contributor(), out));
        out.sort((a, b) -> a.name().compareTo(b.name()));
        return new View(overall(out), clock.instant(), out);
    }

    private void collect(String name, HealthContributor contributor, List<Component> out) {
        if (contributor instanceof HealthIndicator indicator) {
            long start = System.nanoTime();
            String status;
            try {
                status = indicator.health(false).getStatus().getCode();
            } catch (RuntimeException e) {
                status = "DOWN";
            }
            out.add(new Component(name, status, (System.nanoTime() - start) / 1_000_000));
        } else if (contributor instanceof CompositeHealthContributor composite) {
            composite.stream().forEach(c -> collect(name + "/" + c.name(), c.contributor(), out));
        }
    }

    /** Worst first: any DOWN or OUT_OF_SERVICE wins, then UNKNOWN, else UP. */
    private static String overall(List<Component> components) {
        List<String> order = List.of("DOWN", "OUT_OF_SERVICE", "UNKNOWN");
        for (String s : order) {
            if (components.stream().anyMatch(c -> c.status().equals(s))) {
                return s;
            }
        }
        return "UP";
    }
}
