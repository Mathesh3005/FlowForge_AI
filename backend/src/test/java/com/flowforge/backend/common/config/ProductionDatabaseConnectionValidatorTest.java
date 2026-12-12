package com.flowforge.backend.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductionDatabaseConnectionValidatorTest {

    @Test
    void productionRejectsUnencryptedDatabaseUrlsAndMissingPasswords() {
        MockEnvironment unencryptedEnvironment = productionEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db.internal/flowforge?sslmode=require");
        assertThrows(IllegalStateException.class,
                () -> new ProductionDatabaseConnectionValidator(unencryptedEnvironment, mock(JdbcTemplate.class)));

        MockEnvironment missingPassword = productionEnvironment()
                .withProperty("spring.datasource.password", "");
        assertThrows(IllegalStateException.class,
                () -> new ProductionDatabaseConnectionValidator(missingPassword, mock(JdbcTemplate.class)));
    }

    @Test
    void productionRejectsTheDefaultSuperuserName() {
        MockEnvironment environment = productionEnvironment()
                .withProperty("spring.datasource.username", "postgres");

        assertThrows(IllegalStateException.class,
                () -> new ProductionDatabaseConnectionValidator(environment, mock(JdbcTemplate.class)));
    }

    @Test
    void productionRejectsElevatedRolesAndUnencryptedConnections() throws Exception {
        MockEnvironment environment = productionEnvironment();
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        ProductionDatabaseConnectionValidator validator =
                new ProductionDatabaseConnectionValidator(environment, jdbcTemplate);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class))).thenReturn(true);

        assertThrows(IllegalStateException.class,
                () -> validator.run(new DefaultApplicationArguments(new String[0])));

        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class))).thenReturn(false, false);
        assertThrows(IllegalStateException.class,
                () -> validator.run(new DefaultApplicationArguments(new String[0])));
    }

    @Test
    void productionAcceptsARestrictedRoleOnVerifiedTls() throws Exception {
        MockEnvironment environment = productionEnvironment();
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        ProductionDatabaseConnectionValidator validator =
                new ProductionDatabaseConnectionValidator(environment, jdbcTemplate);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class))).thenReturn(false, true);

        assertDoesNotThrow(() -> validator.run(new DefaultApplicationArguments(new String[0])));
    }

    @Test
    void localProfileDoesNotApplyProductionDatabaseChecks() throws Exception {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("local");
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        ProductionDatabaseConnectionValidator validator =
                new ProductionDatabaseConnectionValidator(environment, jdbcTemplate);

        assertDoesNotThrow(() -> validator.run(new DefaultApplicationArguments(new String[0])));
        verify(jdbcTemplate, never()).queryForObject(anyString(), eq(Boolean.class));
    }

    private static MockEnvironment productionEnvironment() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db.internal/flowforge?sslmode=verify-full")
                .withProperty("spring.datasource.username", "flowforge_app")
                .withProperty("spring.datasource.password", "local-test-password-not-secret");
        environment.setActiveProfiles("prod");
        return environment;
    }
}
