-- Split DDL ownership (*_migrator) from runtime DML (*_svc) and replace
-- pfos_readonly_backup with NOLOGIN bkp_reader so runtime services cannot run DDL.

DO $$
DECLARE
    svc text;
    mig_role text;
    svc_role text;
BEGIN
    FOREACH svc IN ARRAY ARRAY['identity', 'ledger', 'planning', 'insight', 'document', 'sync']
    LOOP
        mig_role := svc || '_migrator';
        svc_role := svc || '_svc';

        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = mig_role) THEN
            EXECUTE format('CREATE ROLE %I LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE', mig_role);
        END IF;

        EXECUTE format('GRANT USAGE ON SCHEMA ext TO %I', mig_role);
        EXECUTE format('ALTER SCHEMA %I OWNER TO %I', svc, mig_role);
        EXECUTE format('GRANT USAGE ON SCHEMA %I TO %I', svc, svc_role);

        EXECUTE format(
            'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA %I GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO %I',
            mig_role, svc, svc_role
        );
        EXECUTE format(
            'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA %I GRANT USAGE, SELECT ON SEQUENCES TO %I',
            mig_role, svc, svc_role
        );
    END LOOP;
END
$$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'bkp_reader') THEN
        CREATE ROLE bkp_reader NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE;
    ELSE
        ALTER ROLE bkp_reader NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE;
    END IF;
END
$$;

GRANT USAGE ON SCHEMA identity, ledger, planning, insight, document, sync TO bkp_reader;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'pfos_readonly_backup') THEN
        REVOKE ALL ON SCHEMA identity, ledger, planning, insight, document, sync FROM pfos_readonly_backup;
        DROP ROLE pfos_readonly_backup;
    END IF;
END
$$;
