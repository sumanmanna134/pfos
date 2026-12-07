# TASK-PLAT-003 · Validation Results (`validation-results-task003.md`)

**Date:** 2026-12-06  
**Host:** macOS (aarch64, Apple Silicon), Docker Desktop `29.7.2` (Docker Compose `v5.4.0`, `8.3 GB` RAM allocated)  
**Compose stack:** [compose.yaml](file:///Users/sumanmanna/Documents/finance_saas/pfos/deploy/compose/compose.yaml) (`make setup && make start`)

> **Local test proxy note:** The host environment runs a local HTTP proxy (`HTTP_PROXY=http://127.0.0.1:51732`) that rejects direct IP URLs (`Direct IP access is not allowed`), so host `curl` checks against `127.0.0.1:8080` used `curl --noproxy '*'`.

---

## 1. Acceptance Matrix (`TEST-CMP-001` … `TEST-CMP-016`)

| ID | Check Run | Observed Result | Status |
|---|---|---|---|
| **TEST-CMP-001** | Ran `make setup` twice and compared `sha256sum deploy/secrets/*` before/after | 1st run created `18` items (`16` secrets, `rabbitmq-definitions.json`, `../../.env`). 2nd run: `Created (0)`, `Already existed (18)`, `diff -u` empty (zero checksum changes); `deploy/secrets` mode `700`, files `600`. | ✅ Pass |
| **TEST-CMP-002** | `docker run --rm --network pfos_data curlimages/curl -m 5 https://example.com` | Timed out (`curl: (28) Resolving timed out after 5002 milliseconds`) — no internet route from `pfos_data`. | ✅ Pass |
| **TEST-CMP-003** | `curl --noproxy '*' -sS http://127.0.0.1:8080/healthz` | `HTTP/1.1 200 OK`, body `ok`. | ✅ Pass |
| **TEST-CMP-004** | `has_schema_privilege(role, schema, 'USAGE')` across all 6 service roles × 9 schemas | Exact `54`-row matrix returned `t` **only** for each role's own schema and `ext`; `f` for every other service schema, `public`, and `platform`. | ✅ Pass |
| **TEST-CMP-005** | As `ledger_svc`: `CREATE TABLE public.x(i int);` | `ERROR: permission denied for schema public`. | ✅ Pass |
| **TEST-CMP-006** | As `ledger_svc`: `SELECT ext.similarity('a','b');` (also checked `backup_svc` on `pfos_ops`) | `similarity = 0` (`1 row`); `backup_svc` connected to `pfos_ops` cleanly. | ✅ Pass |
| **TEST-CMP-007** | `docker compose -f deploy/compose/compose.yaml run --rm db-init` | `Flyway OSS Edition 11.20.3`: `Successfully validated 4 migrations`, `Current version of schema "platform": 2`, `Schema "platform" is up to date. No migration necessary.` | ✅ Pass |
| **TEST-CMP-008** | `valkey-cli ping` (unauthenticated vs authenticated) + `SET` → restart `valkey` → `GET` | Unauth returned `NOAUTH Authentication required.`; auth returned `PONG`; `cmp008_canary="alive"` survived container restart via AOF (`1` cleaned up after). | ✅ Pass |
| **TEST-CMP-009** | `rabbitmqctl list_vhosts`, `list_exchanges -p pfos`, `list_users`, `list_permissions`, AMQP `guest` test | Vhost `pfos` (`default_queue_type=quorum`); exchanges `pfos.events` (`topic`) & `pfos.dlx` (`topic`); policy `pfos-delivery-limit` (`delivery-limit: 10`, `dead-letter-exchange: pfos.dlx`); all 7 users (`ops_admin` `[administrator]`, 6 `[]`) limited to `^pfos\..*`; remote `guest` rejected (`ConnectionResetError`). | ✅ Pass |
| **TEST-CMP-010** | Connect as `ledger_svc` on AMQP `5672`, declare `pfos.test-quorum` with `durable=true` and zero type args; inspect via `rabbitmqctl list_queues` | Queue created cleanly with `type = quorum` and `policy = pfos-delivery-limit` (deleted after check). | ✅ Pass |
| **TEST-CMP-011** | Publish via AMQP `5672` as `ledger_svc` to `pfos.events` vs `amq.topic` | `pfos.events` accepted (`Channel.Flow` sync succeeded); `amq.topic` closed channel with AMQP `reply_code = 403` (`ACCESS_REFUSED`). | ✅ Pass |
| **TEST-CMP-012** | `curl --noproxy '*' -sI http://127.0.0.1:8080/` | `HTTP/1.1 200 OK`, `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`, `Permissions-Policy`, and no `Server` header. | ✅ Pass |
| **TEST-CMP-013** | `curl --noproxy '*' -sS -w '\nHTTP_CODE:%{http_code}\n' http://127.0.0.1:8080/api/v1/me` | `HTTP_CODE:503`, body `{"success":false,"data":null,"error":{"code":"MAINTENANCE_IN_PROGRESS","category":"EXTERNAL","message":"Service is temporarily in maintenance","retryable":true},"meta":{"version":"v1"}}`. | ✅ Pass |
| **TEST-CMP-014** | Linux CI UID `10001` read check on `644` bind-mounted secret inside `700` dir | Not executed on macOS host (`Darwin` writes `600`; `setup.sh` applies `644` on Linux for CI verification in `TASK-PLAT-004`). | ⏸️ Pending Linux CI |
| **TEST-CMP-015** | `./tools/check-ports.sh` on `compose.yaml`, then on a temp copy exposing Postgres `5432:5432` | Clean file passed (`only edge publishes 127.0.0.1:8080 -> 8080`). Temp copy exited `1` with `postgres: unexpected published port :5432->5432`. | ✅ Pass |
| **TEST-CMP-016** | `make clean` → inspect volumes & secrets; run `make nuke-data` without `I_UNDERSTAND` phrase | `make clean` stopped containers (`edge`, `postgres`, `valkey`, `rabbitmq` removed) while all 4 `pfos_*` volumes and `deploy/secrets/*` stayed intact; `make nuke-data` exited non-zero refusing deletion cleanly. | ✅ Pass |

---

## 2. Measured Container State & Idle Memory (`D8`)

After `make start` (`docker compose -f deploy/compose/compose.yaml up -d --wait`, `~6.4 s`):

| Container | Status (`make ps`) | Memory Limit | Measured Idle Usage | % of Limit |
|---|---|---|---|---|
| `pfos-edge-1` | `Up (healthy)` (`127.0.0.1:8080->8080/tcp`) | `64 MiB` | `24.37 MiB` | `38.08%` |
| `pfos-postgres-1` | `Up (healthy)` (`5432/tcp` internal) | `768 MiB` | `47.54 MiB` | `6.19%` |
| `pfos-valkey-1` | `Up (healthy)` (`6379/tcp` internal) | `128 MiB` | `19.82 MiB` | `15.49%` |
| `pfos-rabbitmq-1` | `Up (healthy)` (internal only) | `512 MiB` | `209.5 MiB` | `40.91%` |
| `pfos-db-init-1` | `Exited (0)` | `256 MiB` | one-shot job (`0` running) | — |

---

## 3. 2026-12-07 Review Remediation Checks (`PG_MAJOR`, `H1`–`H5`)

| Item | Check Run | Observed Result | Status |
|---|---|---|---|
| **PG_MAJOR / Volume Mount** | `docker image inspect postgres:17-trixie@sha256:97fb5337... --format '{{range .Config.Env}}{{println .}}{{end}}'` | `PG_MAJOR=17`, `PG_VERSION=17.12-1.pgdg13+1` — `/var/lib/postgresql/data` volume mount in [compose.yaml](file:///Users/sumanmanna/Documents/finance_saas/pfos/deploy/compose/compose.yaml) matches PG 17. | ✅ Pass |
| **H1 (Migrator vs Runtime)** | `db-init` Flyway `V3__migrator_roles_and_backup_nologin.sql`, plus `psql` tests as `identity_svc` and `identity_migrator` | Flyway `platform` migrated `v2 -> v3` + `R__role_passwords`; all 6 schemas owned by `*_migrator`; `identity_svc` failed `CREATE TABLE` (`ERROR: permission denied for schema identity`); `identity_migrator` created table and `identity_svc` read/wrote rows via default privileges. | ✅ Pass |
| **H5 (`bkp_reader` NOLOGIN)** | Query `pg_roles` + `psql -U bkp_reader -d pfos` | `bkp_reader` has `rolcanlogin = f`; `pfos_readonly_backup` dropped; login attempt returned `FATAL: role "bkp_reader" is not permitted to log in`. | ✅ Pass |
| **H2 (Caddy 503 JSON)** | `curl --noproxy '*' -s -H 'X-Correlation-Id: corr-abc-123' /api/v1/test` and invalid `X-Correlation-Id` | HTTP `503` JSON with `code="GATEWAY_UNAVAILABLE"`, `category="INFRASTRUCTURE"`, `retryable=true`, `meta.version="v1"`, `requestId`, sanitized `correlationId`, and `timestamp`. | ✅ Pass |
| **H3 (RabbitMQ Scope + DLQ)** | `rabbitmqctl list_permissions -p pfos`, `list_policies -p pfos`, queue policy check, plus live AMQP `5672` check as `ledger_svc` | Service users scoped to `^pfos\.<svc>\..*`; `pfos-delivery-limit` applied to `pfos.ledger.smoke` and excluded `pfos.ledger.smoke.dlq`. Live AMQP `5672` as `ledger_svc` declared/deleted `pfos.ledger.amqpcheck`, bound to `pfos.events` & `pfos.dlx`, published/consumed `'ok'`, passed passive `Exchange.Declare("pfos.events")`, and failed `403 ACCESS_REFUSED` on active `Exchange.Declare("pfos.events")` and `pfos.planning.amqpcheck`. | ✅ Pass |
| **H4 (Hardening)** | `docker inspect pfos-postgres-1 pfos-valkey-1 pfos-rabbitmq-1 pfos-edge-1` | All services run with `CapDrop=[ALL]`, `SecurityOpt=[no-new-privileges:true]`, `Log=json-file:10m:3`, Valkey `/tmp` `tmpfs` (`PONG` ok), minimal `CapAdd` only on Postgres & RabbitMQ. | ✅ Pass |
