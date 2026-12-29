#!/bin/sh
# Keep LF line endings: this script is bind-mounted and run by Linux /bin/sh.
set -eu

: "${BANK_DB_RUNTIME_PASSWORD:?BANK_DB_RUNTIME_PASSWORD is required}"
: "${BANK_DB_MIGRATOR_PASSWORD:?BANK_DB_MIGRATOR_PASSWORD is required}"

psql --set=ON_ERROR_STOP=1 \
    --set=runtime_password="$BANK_DB_RUNTIME_PASSWORD" \
    --set=migrator_password="$BANK_DB_MIGRATOR_PASSWORD" <<'SQL'
SELECT format('CREATE ROLE bank_runtime LOGIN PASSWORD %L', :'runtime_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'bank_runtime');
\gexec

SELECT format('CREATE ROLE bank_migrator LOGIN PASSWORD %L', :'migrator_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'bank_migrator');
\gexec

ALTER ROLE bank_runtime WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS
    PASSWORD :'runtime_password';
ALTER ROLE bank_migrator WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS
    PASSWORD :'migrator_password';

GRANT CONNECT ON DATABASE bank TO bank_runtime, bank_migrator;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO bank_runtime, bank_migrator;
GRANT CREATE ON SCHEMA public TO bank_migrator;

DO $$
DECLARE
    object_record record;
BEGIN
    FOR object_record IN SELECT tablename FROM pg_tables WHERE schemaname = 'public' LOOP
        EXECUTE format('ALTER TABLE public.%I OWNER TO bank_migrator', object_record.tablename);
    END LOOP;

    FOR object_record IN SELECT sequence_name FROM information_schema.sequences
            WHERE sequence_schema = 'public' LOOP
        EXECUTE format('ALTER SEQUENCE public.%I OWNER TO bank_migrator', object_record.sequence_name);
    END LOOP;
END;
$$;

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO bank_runtime;
GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO bank_runtime;
ALTER DEFAULT PRIVILEGES FOR ROLE bank_migrator IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO bank_runtime;
ALTER DEFAULT PRIVILEGES FOR ROLE bank_migrator IN SCHEMA public
    GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO bank_runtime;

SELECT 'REVOKE UPDATE, DELETE ON TABLE public.audit_event FROM bank_runtime'
WHERE to_regclass('public.audit_event') IS NOT NULL;
\gexec
SELECT 'REVOKE UPDATE, DELETE ON TABLE public.account_deposit FROM bank_runtime'
WHERE to_regclass('public.account_deposit') IS NOT NULL;
\gexec
SELECT 'REVOKE ALL ON TABLE public.flyway_schema_history FROM bank_runtime'
WHERE to_regclass('public.flyway_schema_history') IS NOT NULL;
\gexec

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'bank_runtime'
            AND (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)) THEN
        RAISE EXCEPTION 'bank_runtime has elevated role privileges';
    END IF;
    IF has_database_privilege('bank_runtime', 'bank', 'CREATE')
            OR has_schema_privilege('bank_runtime', 'public', 'CREATE') THEN
        RAISE EXCEPTION 'bank_runtime has DDL privileges';
    END IF;
END;
$$;
SQL