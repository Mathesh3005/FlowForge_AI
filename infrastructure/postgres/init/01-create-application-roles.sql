\getenv app_database POSTGRES_DB
\getenv runtime_password DB_PASSWORD
\getenv migration_password DB_MIGRATION_PASSWORD

CREATE ROLE flowforge_migrator LOGIN PASSWORD :'migration_password';
CREATE ROLE flowforge_app LOGIN PASSWORD :'runtime_password';

ALTER DATABASE :"app_database" OWNER TO flowforge_migrator;
GRANT CONNECT ON DATABASE :"app_database" TO flowforge_app;
ALTER SCHEMA public OWNER TO flowforge_migrator;
GRANT USAGE ON SCHEMA public TO flowforge_app;

ALTER DEFAULT PRIVILEGES FOR ROLE flowforge_migrator IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO flowforge_app;
ALTER DEFAULT PRIVILEGES FOR ROLE flowforge_migrator IN SCHEMA public
    GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO flowforge_app;