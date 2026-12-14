package com.rased;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * Entry point of the Rased modular monolith.
 *
 * <p>Every direct sub-package of {@code com.rased} is a Spring Modulith application module. See
 * ADR-0001 (modular monolith) and ADR-0002 (hexagonal domain).
 */
@SpringBootApplication
public class RasedApplication {

    public static void main(String[] args) {
        SpringApplication.run(RasedApplication.class, args);
    }

    /** One UTC clock for the whole app; tests replace it with a fixed clock. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
