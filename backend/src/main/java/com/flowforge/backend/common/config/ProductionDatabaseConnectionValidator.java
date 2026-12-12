package com.flowforge.backend.common.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class ProductionDatabaseConnectionValidator implements ApplicationRunner {

    private final Environment environment;
    private final JdbcTemplate jdbcTemplate;
    private final boolean production;

    public ProductionDatabaseConnectionValidator(Environment environment, JdbcTemplate jdbcTemplate) {
        this.environment = environment;
        this.jdbcTemplate = jdbcTemplate;
        this.production = environment.acceptsProfiles(Profiles.of("prod", "production"));
        if (production) {
            validateConfiguration();
        }
    }

    @Override
    public void run(ApplicationArguments arguments) {
        if (!production) {
            return;
        }

        Boolean elevatedRole = jdbcTemplate.queryForObject(
                "SELECT rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls "
                        + "FROM pg_roles WHERE rolname = current_user",
                Boolean.class);
        if (!Boolean.FALSE.equals(elevatedRole)) {
            throw new IllegalStateException(
                    "Production database connections must use a non-privileged application or migration role.");
        }

        Boolean encryptedConnection = jdbcTemplate.queryForObject(
                "SELECT ssl FROM pg_stat_ssl WHERE pid = pg_backend_pid()",
                Boolean.class);
        if (!Boolean.TRUE.equals(encryptedConnection)) {
            throw new IllegalStateException("Production database connections must use verified TLS.");
        }
    }

    private void validateConfiguration() {
        String jdbcUrl = environment.getProperty("spring.datasource.url", "").trim();
        String username = environment.getProperty("spring.datasource.username", "").trim();
        String password = environment.getProperty("spring.datasource.password", "").trim();
        if (!jdbcUrl.toLowerCase(Locale.ROOT).startsWith("jdbc:postgresql://")
                || !usesVerifyFull(jdbcUrl)) {
            throw new IllegalStateException(
                    "Production requires a PostgreSQL JDBC URL with sslmode=verify-full.");
        }
        if (username.isBlank() || "postgres".equalsIgnoreCase(username)
                || "flowforge_admin".equalsIgnoreCase(username)) {
            throw new IllegalStateException("Production requires a dedicated non-superuser database role.");
        }
        String normalizedPassword = password.toLowerCase(Locale.ROOT);
        if (password.isBlank() || password.contains("${") || normalizedPassword.contains("placeholder")
                || normalizedPassword.contains("replace-with") || normalizedPassword.contains("change-me")) {
            throw new IllegalStateException("Production requires a configured database password.");
        }
    }

    private static boolean usesVerifyFull(String jdbcUrl) {
        int queryStart = jdbcUrl.indexOf('?');
        if (queryStart < 0) {
            return false;
        }
        for (String parameter : jdbcUrl.substring(queryStart + 1).split("&")) {
            String[] pair = parameter.split("=", 2);
            if (pair.length == 2 && "sslmode".equalsIgnoreCase(pair[0])
                    && "verify-full".equalsIgnoreCase(pair[1])) {
                return true;
            }
        }
        return false;
    }
}
