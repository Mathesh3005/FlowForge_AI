package com.flowforge.backend.integration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class FlywayMigrationValidationIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private Flyway flyway;

    @Test
    void allAppliedMigrationsValidateAndNoMigrationsArePending() {
        flyway.validate();

        assertTrue(flyway.info().applied().length > 0);
        assertEquals(0, flyway.info().pending().length);
    }
}
