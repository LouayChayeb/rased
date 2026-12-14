package com.rased;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Starts the whole application against a real PostgreSQL (in Docker, via Testcontainers) and
 * checks that the Flyway baseline ran. Needs Docker, so it runs in the {@code verify} phase.
 */
@SpringBootTest
@Import(ApplicationStartsIT.Containers.class)
class ApplicationStartsIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            // Same image as docker-compose.yml, so tests run on what we run locally.
            return new PostgreSQLContainer(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
        }
    }

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void contextStarts_andBaselineMigrationApplied() {
        Integer applied = jdbc.queryForObject(
                "select count(*) from flyway_schema_history where version = '1' and success", Integer.class);
        Integer vector =
                jdbc.queryForObject("select count(*) from pg_extension where extname = 'vector'", Integer.class);

        assertThat(applied).isEqualTo(1);
        assertThat(vector).isEqualTo(1);
    }
}
