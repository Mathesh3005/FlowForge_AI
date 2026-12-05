# Local Setup

Prerequisites: Java 21, Maven Wrapper in `backend`, and PostgreSQL compatible with the configured migrations. Configure `DB_URL` (defaults to `jdbc:postgresql://localhost:5432/flowforge_ai`), `DB_USERNAME` (defaults to `flowforge_app`), and `DB_PASSWORD` in the environment. Ensure the target database is available before starting; Flyway applies migrations and Hibernate validates mappings.

From the backend directory, run `mvnw.cmd clean verify` to compile, test, validate Flyway/schema compatibility, and package. Start the application with the Maven Spring Boot run goal after configuring the database. Registration is disabled unless `FLOWFORGE_REGISTRATION_ENABLED=true`; local session cookies default to non-secure and should not be used that way over an untrusted network.
