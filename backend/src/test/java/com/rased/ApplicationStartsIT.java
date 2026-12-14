package com.rased;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Starts the whole application against a real PostgreSQL (in Docker, via Testcontainers) and
 * checks that the Flyway baseline ran. Needs Docker, so it runs in the {@code verify} phase.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class ApplicationStartsIT {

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
