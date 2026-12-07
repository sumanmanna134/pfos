REVOKE ALL ON SCHEMA public FROM PUBLIC;
REVOKE ALL ON SCHEMA platform FROM PUBLIC;

CREATE SCHEMA IF NOT EXISTS ext;
REVOKE ALL ON SCHEMA ext FROM PUBLIC;

CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA ext;
CREATE EXTENSION IF NOT EXISTS unaccent WITH SCHEMA ext;
CREATE EXTENSION IF NOT EXISTS pgcrypto WITH SCHEMA ext;

DO $$
DECLARE
    role_name text;
BEGIN
    FOREACH role_name IN ARRAY ARRAY[
        'identity_svc',
        'ledger_svc',
        'planning_svc',
        'insight_svc',
        'document_svc',
        'sync_svc',
        'backup_svc',
        'pfos_readonly_backup'
    ]
    LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = role_name) THEN
            EXECUTE format('CREATE ROLE %I LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE', role_name);
        END IF;
    END LOOP;
END
$$;

GRANT USAGE ON SCHEMA ext TO
    identity_svc, ledger_svc, planning_svc, insight_svc, document_svc, sync_svc;

CREATE SCHEMA IF NOT EXISTS identity AUTHORIZATION identity_svc;
CREATE SCHEMA IF NOT EXISTS ledger   AUTHORIZATION ledger_svc;
CREATE SCHEMA IF NOT EXISTS planning AUTHORIZATION planning_svc;
CREATE SCHEMA IF NOT EXISTS insight  AUTHORIZATION insight_svc;
CREATE SCHEMA IF NOT EXISTS document AUTHORIZATION document_svc;
CREATE SCHEMA IF NOT EXISTS sync     AUTHORIZATION sync_svc;

REVOKE ALL ON SCHEMA identity FROM PUBLIC;
REVOKE ALL ON SCHEMA ledger   FROM PUBLIC;
REVOKE ALL ON SCHEMA planning FROM PUBLIC;
REVOKE ALL ON SCHEMA insight  FROM PUBLIC;
REVOKE ALL ON SCHEMA document FROM PUBLIC;
REVOKE ALL ON SCHEMA sync     FROM PUBLIC;

-- Read-only role baseline (S6 expands per-table SELECT grants cleanly)
GRANT USAGE ON SCHEMA identity, ledger, planning, insight, document, sync TO pfos_readonly_backup;
