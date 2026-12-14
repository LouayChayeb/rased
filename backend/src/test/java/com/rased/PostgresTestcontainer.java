package com.rased;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Real PostgreSQL + pgvector in Docker for integration tests. Import it with
 * {@code @Import(PostgresTestcontainer.class)}; Spring Boot points the datasource at it.
 */
// Every test that starts the app screens payments, and screening needs Redis (US-18).
@Import(RedisTestcontainer.class)
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestcontainer {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        // Same image as docker-compose.yml, so tests run on what we run locally.
        return new PostgreSQLContainer(
                        DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"))
                // The app role, so migrations grant it the same rights as in docker-compose.
                .withInitScript("testcontainers/postgres-roles.sql");
    }
}
