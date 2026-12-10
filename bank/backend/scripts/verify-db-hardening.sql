DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'bank_runtime') THEN
        RAISE EXCEPTION 'bank_runtime role is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'bank_migrator') THEN
        RAISE EXCEPTION 'bank_migrator role is missing';
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'bank_runtime'
            AND (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)) THEN
        RAISE EXCEPTION 'bank_runtime has elevated role privileges';
    END IF;
    IF has_database_privilege('bank_runtime', 'bank', 'CREATE')
            OR has_schema_privilege('bank_runtime', 'public', 'CREATE') THEN
        RAISE EXCEPTION 'bank_runtime has DDL privileges';
    END IF;
    IF has_schema_privilege('bank_migrator', 'public', 'CREATE') IS NOT TRUE THEN
        RAISE EXCEPTION 'bank_migrator cannot create schema objects';
    END IF;
    IF has_table_privilege('bank_runtime', 'public.audit_event', 'UPDATE')
            OR has_table_privilege('bank_runtime', 'public.audit_event', 'DELETE')
            OR has_table_privilege('bank_runtime', 'public.account_deposit', 'UPDATE')
            OR has_table_privilege('bank_runtime', 'public.account_deposit', 'DELETE') THEN
        RAISE EXCEPTION 'bank_runtime can mutate append-only records';
    END IF;
    IF has_table_privilege('bank_runtime', 'public.audit_event', 'INSERT') IS NOT TRUE
            OR has_table_privilege('bank_runtime', 'public.account_deposit', 'INSERT') IS NOT TRUE THEN
        RAISE EXCEPTION 'bank_runtime cannot append audit or deposit records';
    END IF;
    IF has_table_privilege('bank_runtime', 'public.flyway_schema_history', 'SELECT')
            OR has_table_privilege('bank_runtime', 'public.flyway_schema_history', 'INSERT') THEN
        RAISE EXCEPTION 'bank_runtime can access Flyway history';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_trigger t
            JOIN pg_class c ON c.oid = t.tgrelid
            JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = 'public' AND c.relname = 'audit_event'
                AND t.tgname = 'audit_event_append_only' AND NOT t.tgisinternal)
            OR NOT EXISTS (SELECT 1 FROM pg_trigger t
            JOIN pg_class c ON c.oid = t.tgrelid
            JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = 'public' AND c.relname = 'account_deposit'
                AND t.tgname = 'account_deposit_append_only' AND NOT t.tgisinternal) THEN
        RAISE EXCEPTION 'append-only database triggers are missing';
    END IF;
END;
$$;

SELECT 'Bank database hardening checks passed' AS result;