package com.rased;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;

/**
 * Entry point of the Rased modular monolith.
 *
 * <p>Every direct sub-package of {@code com.rased} is a Spring Modulith application module. See
 * ADR-0001 (modular monolith) and ADR-0002 (hexagonal domain).
 *
 * <p>{@code java -jar rased.jar replay --decision=<id>} replays one past decision and exits (US-25):
 * 0 identical, 1 different, 2 not replayable, 3 unknown decision or bad arguments. It uses the same
 * database and Elasticsearch settings as the server, on a random port, without the background jobs.
 *
 * <p>{@code java -jar rased.jar verify-audit} checks the audit hash chain and exits: 0 intact,
 * 1 broken (TC-40, after a restore).
 */
@SpringBootApplication
public class RasedApplication {

    /** The first argument that turns the app into the one-off replay command. */
    public static final String REPLAY = "replay";

    /** The first argument that turns the app into the one-off audit chain check. */
    public static final String VERIFY_AUDIT = "verify-audit";

    /** Every one-off command: started without a web port or background jobs, then exits. */
    static final Set<String> COMMANDS = Set.of(REPLAY, VERIFY_AUDIT);

    /** Background work a one-off command must not start. Command-line values beat the environment. */
    static final List<String> COMMAND_SETTINGS = List.of(
            "--server.port=0",
            "--spring.main.banner-mode=off",
            "--spring.kafka.listener.auto-startup=false",
            "--rased.lists.scheduler-enabled=false",
            "--rased.audit.verify-enabled=false",
            "--rased.outbox.relay-enabled=false",
            // No payment is waiting on a one-off command, and its JVM is cold: the first search
            // would often miss the 100 ms payment limit and the replay would fail for nothing.
            "--rased.screening.search-timeout=10s");

    public static void main(String[] args) {
        if (args.length > 0 && COMMANDS.contains(args[0])) {
            var all = new ArrayList<>(List.of(args));
            all.addAll(COMMAND_SETTINGS);
            ConfigurableApplicationContext context =
                    SpringApplication.run(RasedApplication.class, all.toArray(String[]::new));
            System.exit(SpringApplication.exit(context));
        }
        SpringApplication.run(RasedApplication.class, args);
    }

    /** One UTC clock for the whole app; tests replace it with a fixed clock. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
