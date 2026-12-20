# Identity Service (`services/identity-service`)

Single-owner identity authority, internal ES256 JWT minting, JWKS publishing, and security audit trail for PFOS (`TASK-AUTH-001`).

---

## PostgreSQL Role Separation

Platform migration `deploy/postgres/platform/V3__migrator_roles_and_backup_nologin.sql` creates two distinct database roles for the `identity` schema:

| Role | Purpose | Privileges on Schema `identity` |
|---|---|---|
| `identity_migrator` | Flyway schema owner (`spring.flyway.*`) | Owns schema `identity` (`CREATE`, `ALTER`, `DROP`, Flyway `flyway_schema_history`) |
| `identity_svc` | Runtime application user (`spring.datasource.*`) | `USAGE` on schema + default DML (`SELECT`, `INSERT`, `UPDATE`, `DELETE` on tables; `USAGE`, `SELECT` on sequences). **Denied `CREATE TABLE` and `TRUNCATE`** (PostgreSQL `SQLSTATE 42501`). |

*(Append-only protection `REVOKE UPDATE, DELETE ON identity.security_event, identity.audit_log FROM identity_svc` is applied in `V1__identity_schema.sql` under `PPO-7` / `A-03`.)*

---

## Secrets Inventory

All local secrets are generated idempotently into `deploy/secrets/` (`chmod 700` dir) by `./tools/setup.sh` and mounted read-only into the `identity` container at `/run/secrets/<name>` via `spring.config.import: optional:configtree:/run/secrets/`. Secrets are never stored in Git or passed as plain environment variables.

| Secret File | Encoding / Size | Mounted Path | Consumer & Purpose |
|---|---|---|---|
| `pg_identity_svc_password` | URL-safe base64 (32 random bytes, 43 chars) | `/run/secrets/pg_identity_svc_password` | App runtime `DataSource` (`identity_svc`) |
| `pg_identity_migrator_password` | URL-safe base64 (32 random bytes, 43 chars) | `/run/secrets/pg_identity_migrator_password` | Flyway migrations (`identity_migrator`) |
| `identity_gateway_client_secret` | URL-safe base64 (32 random bytes, 43 chars) | `/run/secrets/identity_gateway_client_secret` | Shared secret for Gateway → Identity internal HTTP Basic auth (`PPO-8` / `A-04`) |
| `identity_kek` | Standard base64 (32 random bytes, 44 chars) | `/run/secrets/identity_kek` | 256-bit Key Encryption Key (AES-GCM wrapping of ES256 signing private keys in `PPO-9` / `A-05`) |
| `identity_pii_pepper` | URL-safe base64 (32 random bytes, 43 chars) | `/run/secrets/identity_pii_pepper` | HMAC-SHA256 pepper for hashing client IP / User-Agent in `security_event` (`PPO-7` / `A-03`) |

*(Note: One-time first-owner bootstrap token generation belongs to `PPO-10` / `A-06`.)*

---

## Ports & Network Rules

- **App HTTP:** `8080` (reachable only on internal `app` network; edge Caddy never routes `/internal/**`)
- **Management HTTP:** `8081` (exposes `/actuator/health` and `/actuator/prometheus` only)
- **Networks:** `app` (internal) and `data` (internal) — **no `egress` network**

---

## Internal API Authentication (Contract for AUTH-002)

- The API Gateway must send preemptive `Authorization: Basic base64("gateway:" + secret)` on every `/internal/**` request (except `GET /internal/.well-known/jwks.json`, which is `permitAll` on the internal `app` network).
- `identity_gateway_client_secret` is mounted via `/run/secrets/identity_gateway_client_secret` into **both** `gateway` and `identity`.
- The Gateway must **never** forward any client-supplied `Authorization` header to `/internal/**`, and must **never** route `/internal/**` from outside (`edge` returns `404`).
- Error contract (reuses `finance-common` error codes; no new error codes):
  - Missing credentials, wrong username, or wrong secret on `/internal/**` -> `401 AUTH_TOKEN_INVALID`
  - Any JWT principal (`Authorization: Bearer <jwt>`) sent to `/internal/**` -> `403 ACCESS_DENIED` (`401 AUTH_TOKEN_EXPIRED` if expired)
- Fail-fast startup: `identity-service` refuses to start if `identity_gateway_client_secret` is missing, blank, or shorter than 32 characters (or if `identity_pii_pepper` is not base64url of at least 32 bytes).

---

## Build, Test & Run Commands

```bash
# 1. Generate/verify local secrets (idempotent — safe to re-run)
./tools/setup.sh

# 2. Install released finance-common tag & run all unit, ArchUnit, and Testcontainers ITs
make test

# 3. Run only identity-service tests
./tools/install-common.sh
./mvnw -B -pl services/identity-service verify

# 4. Build image & start local stack
make build
make check-ports
make start
make ps
```
