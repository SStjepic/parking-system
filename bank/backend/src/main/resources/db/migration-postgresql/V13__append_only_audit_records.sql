REVOKE UPDATE, DELETE ON TABLE audit_event FROM bank_runtime;
REVOKE UPDATE, DELETE ON TABLE account_deposit FROM bank_runtime;
REVOKE ALL ON TABLE flyway_schema_history FROM bank_runtime;

CREATE FUNCTION reject_append_only_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Rows in % are append-only', TG_TABLE_NAME
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER audit_event_append_only
BEFORE UPDATE OR DELETE ON audit_event
FOR EACH ROW EXECUTE FUNCTION reject_append_only_mutation();

CREATE TRIGGER account_deposit_append_only
BEFORE UPDATE OR DELETE ON account_deposit
FOR EACH ROW EXECUTE FUNCTION reject_append_only_mutation();

DO $$
BEGIN
    IF has_table_privilege('bank_runtime', 'audit_event', 'UPDATE')
            OR has_table_privilege('bank_runtime', 'audit_event', 'DELETE')
            OR has_table_privilege('bank_runtime', 'account_deposit', 'UPDATE')
            OR has_table_privilege('bank_runtime', 'account_deposit', 'DELETE') THEN
        RAISE EXCEPTION 'bank_runtime must not mutate append-only records';
    END IF;
END;
$$;