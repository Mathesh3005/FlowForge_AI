DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'flowforge_app') THEN
        EXECUTE 'REVOKE ALL PRIVILEGES ON TABLE public.flyway_schema_history FROM flowforge_app';
        EXECUTE 'REVOKE ALL PRIVILEGES ON TABLE public.audit_logs FROM flowforge_app';
        EXECUTE 'GRANT SELECT, INSERT ON TABLE public.audit_logs TO flowforge_app';
    END IF;
END;
$$;