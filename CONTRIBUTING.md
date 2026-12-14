# Contributing & Developer Guide (Setup to Production)

End-to-end handbook for new contributors joining **Personal Finance OS (PFOS)**: environment setup, running the local infrastructure stack, building and testing modules, day-to-day maintenance, CI/PR workflow across `dev -> qa -> main`, production releases, and troubleshooting.

---

## Table of Contents

1. [Prerequisites & Toolchain Setup](#1-prerequisites--toolchain-setup)
2. [First-Time Repository & Secrets Setup](#2-first-time-repository--secrets-setup)
3. [Running the Local Infrastructure Stack](#3-running-the-local-infrastructure-stack)
4. [Building, Testing & Coding Standards](#4-building-testing--coding-standards)
5. [Day-to-Day Maintenance & Operations](#5-day-to-day-maintenance--operations)
6. [Git Workflow, Branch Protection & CI Gates](#6-git-workflow-branch-protection--ci-gates)
7. [QA Promotion & Production Release Guide](#7-qa-promotion--production-release-guide)
8. [Troubleshooting Playbook](#8-troubleshooting-playbook)

---

## 1. Prerequisites & Toolchain Setup

Install the following before cloning or running builds:

| Tool | Required Version / Config | Why |
|---|---|---|
| **JDK** | **Java 25** (`.java-version` = `25`, Enforcer `[25,26)`) | Build fails immediately on JDK 11/17/21/27+ |
| **Maven** | Use `./mvnw` (**Apache Maven 3.10.2**, SHA-256 verified in `.mvn/wrapper/maven-wrapper.properties`) | Enforcer permits `[3.9,4)` and rejects global Maven 4.x |
| **Docker** | Docker Desktop / Engine + Compose v2 (`>= 6 GB` RAM, `>= 10 GB` free disk) | Runs PostgreSQL 17, Valkey 8, RabbitMQ 4, Caddy 2, and Testcontainers |
| **Python 3** | Any Python 3.x | Used by `tools/setup.sh` and `tools/check-ports.sh` |
| **pre-commit** | Includes `gitleaks v8.30.0` (`.pre-commit-config.yaml`) | Blocks committing API keys, passwords, or `.env` files locally |
| **curl** & **jq** *(recommended)* | Standard binaries (`jq` optional) | Smoke checks and formatted JSON logs in `make logs` |

### Configure JDK 25

**macOS (`zsh`):**
```zsh
# Example with Amazon Corretto 25 or Eclipse Temurin 25 installed:
export JAVA_HOME=$(/usr/libexec/java_home -v 25)
java -version
```
Add `export JAVA_HOME=$(/usr/libexec/java_home -v 25)` to `~/.zshrc` if your default `java` is another version. Note that `Makefile` also auto-detects Java 25 on macOS via `/usr/libexec/java_home -v 25` when `JAVA_HOME` is unset.

**Linux / Windows (WSL2):**
Ensure `java -version` prints `25.x` and `JAVA_HOME` points to that JDK 25 home.

**IDE Settings:**
- Set Project SDK to **JDK 25**.
- Enable EditorConfig support (`.editorconfig`: UTF-8, LF endings except `*.cmd` CRLF in `.gitattributes`, 4-space Java indent, 2-space YAML/JSON/XML/properties).
- On Windows, use `mvnw.cmd` or WSL2; keep `.gitattributes` line-ending rules intact.

---

## 2. First-Time Repository & Secrets Setup

Run every step in order on a clean machine:

### Step 1 — Clone and check out `dev`
`dev` is the default integration branch.

```bash
git clone https://github.com/sumanmanna134/pfos.git
cd pfos
git switch dev
git pull origin dev
```

### Step 2 — Install pre-commit secret scanning (`gitleaks`)
```bash
pre-commit install
pre-commit run --all-files
```
- Config lives in `.pre-commit-config.yaml` (`gitleaks v8.30.0`) and `.gitleaks.toml` (only `^tests/fixtures/.*` is allow-listed).

### Step 3 — Generate local secrets, RabbitMQ definitions & `.env`
Make sure Docker Desktop / Docker Engine is running first, then run:
```bash
make setup
```
This runs `./tools/setup.sh` (idempotent — safe to re-run without overwriting existing secrets):
1. Checks system warnings (`>= 6 GB` Docker RAM, `>= 10 GB` free disk, and macOS FileVault status).
2. Creates `deploy/secrets/` (`chmod 700`) with random base64url passwords (`[A-Za-z0-9_-]`) for:
   - PostgreSQL superuser (`pg_superuser_password`), backup (`pg_backup_svc_password`), runtime roles (`pg_*_svc_password`), and DDL migrator roles (`pg_*_migrator_password`) for `identity`, `ledger`, `planning`, `insight`, `document`, `sync`.
   - Valkey (`valkey_password`).
   - RabbitMQ service accounts (`rabbitmq_*_password`) + `rabbitmq_ops_admin_password`.
3. Renders `deploy/secrets/rabbitmq-definitions.json` from `deploy/rabbitmq/definitions.template.json` with SHA-256 salted hashes.
4. Copies `.env.example` to `.env` if missing:
   ```dotenv
   COMPOSE_PROFILES=core
   PFOS_VERSION=0.1.0-dev
   EDGE_BIND=127.0.0.1
   EDGE_PORT=8080

   EDGE_MEM_LIMIT=64m
   POSTGRES_MEM_LIMIT=768m
   VALKEY_MEM_LIMIT=128m
   RABBITMQ_MEM_LIMIT=512m
   DB_INIT_MEM_LIMIT=256m
   ```

> **CI note:** In automated Linux runners, `./tools/setup.sh --ci` skips interactive host laptop warnings (RAM/disk/FileVault).
> **Never commit** `.env`, `.env.sonar`, `deploy/secrets/`, `*.key`, `*.age`, or `docs/work/`.

### Step 4 — Verify port exposure policy
Only the `edge` reverse proxy is allowed to bind a host port (`127.0.0.1:8080`). Run:
```bash
make check-ports
```
Expected output:
```text
Port check passed: only edge publishes 127.0.0.1:8080 -> 8080
```

### Step 5 — Start the core infrastructure stack
```bash
make start
make ps
```
What `make start` does (`docker compose -f deploy/compose/compose.yaml up -d --wait`):
1. Starts **`postgres`** (`postgres:17-trixie` pinned digest, `PG_MAJOR=17`, internal `data` network, `scram-sha-256`, healthcheck via `pg_isready`).
2. Runs **`db-init`** (`flyway:11-alpine`) once Postgres is healthy:
   - Validates secret syntax (`[A-Za-z0-9_-]+` in `deploy/postgres/db-init-entrypoint.sh`).
   - Executes `deploy/postgres/platform/V1__baseline.sql` (schemas + `pg_trgm`, `unaccent`, `pgcrypto` under `ext`), `V2__ops_database.sql` (`pfos_ops` database), `V3__migrator_roles_and_backup_nologin.sql` (`*_migrator` schema owners, `*_svc` runtime DML privileges, `bkp_reader` `NOLOGIN`), and `R__role_passwords.sql`.
   - Exits `0` once migrations complete (`Up`/`Exited (0)` is normal for `db-init`).
3. Starts **`valkey`** (`valkey:8`, password-protected AOF store, `/tmp` `tmpfs`), **`rabbitmq`** (`rabbitmq:4-management`, quorum default on vhost `pfos`, `pfos.events` & `pfos.dlx` topic exchanges, `pfos-delivery-limit` excluding `*.dlq`, per-service queue prefixes), and **`edge`** (`caddy:2-alpine`, listening on `127.0.0.1:8080`).

Verify edge health and error contract (when no gateway container is up yet):
```bash
curl -sf http://127.0.0.1:8080/healthz
# Expected: ok

curl -s -H "X-Correlation-Id: local-smoke-1" http://127.0.0.1:8080/api/v1/health
# Expected HTTP 503 JSON with code="GATEWAY_UNAVAILABLE", category="INFRASTRUCTURE",
# meta.version="v1", requestId, correlationId="local-smoke-1", timestamp
```
*(If your shell routes localhost through an HTTP proxy, add `--noproxy '*'` to `curl`.)*

### Step 6 — Run the full Maven build & test suite
First build needs Maven Central network access (subsequent builds run offline with `-o`):
```bash
make test
# runs: ./mvnw -B verify
```
Verify you see `BUILD SUCCESS` with `0` failures/errors/skips across all reactor modules (`pfos-parent`, `finance-common`, `finance-common-core`, `finance-common-spring-boot-starter`, `finance-common-test`, `common-demo-service`, `pfos-root`).

---

## 3. Running the Local Infrastructure Stack

### Network & Security Architecture
- **Networks:**
  - `front` (`internal: false`): `edge` only (`127.0.0.1:8080 -> 8080`).
  - `app` (`internal: true`): `edge <-> gateway <-> internal services`.
  - `data` (`internal: true`): `postgres`, `db-init`, `valkey`, `rabbitmq`, and services needing DB/cache/broker (no internet egress).
  - `egress` (`internal: false`): reserved only for services that genuinely need outbound HTTPS (never Postgres or Identity Service).
- **Container Hardening (`x-pfos-hardening` & `x-pfos-java`):**
  - `cap_drop: [ALL]`, `security_opt: [no-new-privileges:true]`, JSON log rotation (`max-size: 10m`, `max-file: 3`).
  - `postgres` & `rabbitmq` add only the minimal entrypoint capabilities (`CHOWN`, `DAC_OVERRIDE`, `FOWNER`, `SETGID`, `SETUID`).
- **Database Role Separation (`V3__migrator_roles_and_backup_nologin.sql`):**
  - Flyway migrations run as `<svc>_migrator` (owns schema `<svc>`).
  - Application runtime connects as `<svc>_svc` (`USAGE` + `SELECT`/`INSERT`/`UPDATE`/`DELETE` via default privileges; cannot run DDL or `TRUNCATE`).
  - `bkp_reader` is `NOLOGIN` until `S6` backup tasks wire it.

### RabbitMQ Vhost & Queue Rules (`deploy/rabbitmq/definitions.template.json`)
- Vhost: `pfos`, default queue type: `quorum`.
- Exchanges: `pfos.events` (topic) and `pfos.dlx` (topic).
- Policy `pfos-delivery-limit`: `delivery-limit = 10 -> pfos.dlx` applies to all quorum queues **except** `*.dlq` (`^(?!.*\.dlq$).*$`).
- Each service user (`<svc>_svc`) can only configure `^pfos\.<svc>\..*`, write to `pfos.events` or `pfos.<svc>.*`, and read from `pfos.events`, `pfos.dlx`, or `pfos.<svc>.*`. Services must **not** actively re-declare shared exchanges (`pfos.events` / `pfos.dlx`) at startup (use passive check or `shouldDeclare = false`), or RabbitMQ rejects with `403 ACCESS_REFUSED`.

---

## 4. Building, Testing & Coding Standards

### Common Maven Commands
```bash
# Full build and verification (shared library + services)
make test

# Offline build (once ~/.m2 is populated)
./mvnw -B -f shared/finance-common/pom.xml -o verify
./mvnw -B -o verify

# Build and test a single module + its dependencies
./mvnw -B -pl services/identity-service -am verify

# Install shared/finance-common tag + build jars & service Docker images
make build

# Run service release-gate rules (used on qa -> main PRs; fails if any service is -SNAPSHOT)
./mvnw -B -Prelease-check validate

# Validate shared/finance-common itself when cutting a finance-common release tag
./mvnw -B -f shared/finance-common/pom.xml -Prelease-common validate

# Install pinned released finance-common tag into ~/.m2 (verifies .tag-sha marker)
./tools/install-common.sh
```
*(When running `./mvnw` outside `Makefile` on macOS with another default JDK, make sure `JAVA_HOME=$(/usr/libexec/java_home -v 25)` is exported.)*

### ADR-016 Addendum — Two Release Lines & `install-from-tag` (`PPO-35` / `PLAT-007`)
- **Reactor split:** Root `pom.xml` aggregates `build/pfos-parent` + `services/*` only; `shared/finance-common` builds on its own lifecycle (`common-verify` CI job on every PR, `release-common` profile/gate on library release PRs). This allows `qa -> main` service releases (`release-check`) to pass cleanly while `finance-common` develops at `1.0.1-SNAPSHOT` on `dev`/`qa`.
- **Tamper-resistant tag installs:** `tools/install-common.sh` (and `tools/bootstrap.py`) resolves the exact commit SHA of `finance-common-v<version>`, verifies all three artifacts (`finance-common-core`, `finance-common-spring-boot-starter`, `finance-common-test`) exist in `~/.m2/repository`, and only skips reinstallation when `~/.m2/repository/com/pfos/.finance-common-<version>.tag-sha` matches the tag commit SHA.

### Enforced Coding & Architecture Rules
Every build enforces these rules automatically via `build/pfos-parent/pom.xml` (Maven Enforcer) and ArchUnit (`CoreArchitectureTest`, `GeneralCodingRulesTest`, `FinanceArchRules`):

1. **Java & Dependency Hygiene (Maven Enforcer):**
   - Java `[25,26)` and Maven `[3.9,4)` only.
   - All plugins must declare pinned versions (`RequirePluginVersions`).
   - All transitive dependency conflicts fail (`RequireUpperBoundDeps`).
   - **Banned dependencies:** `junit:junit` (use JUnit 5/6), legacy `commons-logging` `< 1.3`, `log4j:log4j`, and `javax.*` (use `jakarta.*`).
   - Dependencies must resolve from Maven Central only (`RequireNoRepositories` — no `<repositories>` in POMs).
2. **Java Coding Rules (ArchUnit):**
   - Never use `System.out`, `System.err`, or `java.util.logging` (use SLF4J).
   - Never use `@Autowired` field injection (use constructor injection).
   - Never use `float` or `double` (`Float`/`Double`) for fields or return types in `..domain..` or `..money..` packages (use `Money` / integer minor units).
   - Controllers (`@RestController` / `@Controller`) must return `ApiResponse` or `ResponseEntity` (unless explicitly marked `@RawResponse`) and must not depend on `..repository..` / `@Repository` directly.
3. **Platform Cross-Cutting Utilities (`shared/finance-common`):**
   - IDs: `OwnerId`, `PrefixedUlid.generate("<prefix>")`, `PathIds`.
   - Money: `Money` (exact minor-unit arithmetic + Jackson serializer/deserializer).
   - Errors & Envelopes: `ApiResponse`, `CommonErrorCode`, `ApplicationException`, `ErrorResponseFactory`, `GlobalExceptionHandler`.
   - Auth & Request Context: `@CurrentOwner`, `PfosSecurityAutoConfiguration`, `RequestContextFilter` (`X-Request-Id` / `X-Correlation-Id`).
   - Idempotency: `@Idempotent` on mutating endpoints returning `ResponseEntity<ApiResponse<T>>`.
   - Security Logging: `PfosLoggingDefaults` emits structured ECS JSON and masks `SensitiveDataMasker` patterns / `@Sensitive` / `@LogSafe`.

### Service Container Standard (when `services/*` Dockerfiles/modules are active)
- `PPO-25` introduces shared `deploy/docker/java-service.Dockerfile` (layered Spring Boot JRE 25 Alpine, non-root UID `10001`, `JAVA_TOOL_OPTIONS` `-XX:+ExitOnOutOfMemoryError`), `tools/docker/build-images.sh`, `.dockerignore` (keeps only runnable `target/*.jar`, excludes `deploy/secrets/`), and Compose `x-pfos-java` (`read_only: true`, `/tmp` `tmpfs`).

---

## 5. Day-to-Day Maintenance & Operations

### Daily Routine
```bash
# Start of day
git switch dev && git pull origin dev
make setup          # harmless if already initialized; picks up new template secrets if pulled
make check-ports
make start
make ps

# Tail structured JSON logs from a container
make logs SVC=edge
make logs SVC=postgres

# Run tests before committing
make test           # or ./mvnw -B -o verify

# Optional local SonarQube scan (requires running SonarQube on 127.0.0.1:9000 + SONAR_TOKEN in .env.sonar)
./tools/sonar-local.sh

# End of day (keeps volumes & deploy/secrets intact)
make stop
```

### Resetting Local State Safely
- **Clean Maven targets + stopped containers (safe — preserves DB volumes and secrets):**
  ```bash
  make clean
  ```
- **Destructive full wipe of local Docker volumes (Postgres, Valkey, RabbitMQ, Caddy):**
  ```bash
  make nuke-data I_UNDERSTAND=delete-all-financial-data
  make setup
  make start
  ```
- **Placeholder targets (implemented in later sprints):**
  - `make migrate` — service Flyway migrations (`TASK-AUTH-001`; platform baseline runs via `db-init` on `make start`).
  - `make backup` / `make restore` — database backups (`TASK-OPS-001` / Sprint 6).

---

## 6. Git Workflow, Branch Protection & CI Gates

### Branch Architecture (`dev -> qa -> main`)
| Branch | Purpose | Allows `-SNAPSHOT`? | Who Can Merge Here | Merge Method |
|---|---|---|---|---|
| `feat/*`, `fix/*`, `chore/*`, `docs/*` | Short-lived developer branches | Yes | Author -> PR to `dev` | — |
| `dev` *(default)* | Continuous integration branch | Yes (`1.0.1-SNAPSHOT`, etc.) | PRs from feature/fix/chore/docs/release branches | PR |
| `qa` | Staging & QA verification branch | Yes during release candidate soak, clean at release | **Only PRs from `dev`** | **Merge commit only** |
| `main` | Production release branch | **Never (`release-check` blocks it)** | **Only PRs from `qa`** | **Merge commit only** |

Direct pushes to `dev`, `qa`, and `main` are blocked by GitHub branch rulesets (empty bypass list).

### Step-by-Step Feature / Bugfix PR Flow
```bash
# 1. Always start from latest origin/dev
git fetch origin
git switch -c feat/<ticket-or-short-name> origin/dev

# 2. Develop & run local verification
make test
make check-ports

# 3. Commit (gitleaks pre-commit runs automatically)
git add <files>
git commit -m "feat(<scope>): concise summary (PPO-XX)"

# 4. Push and open a PR targeting dev
git push -u origin feat/<ticket-or-short-name>
```
Open the PR on GitHub with **base = `dev`**, wait for every required CI check to pass, then merge.

### Automated CI Jobs (`.github/workflows/ci.yml` & `coverity.yml`)
| Job | Runs On | Purpose |
|---|---|---|
| `build-verify` | PR & push to `dev`, `qa`, `main` | JDK 25 + `./mvnw -B verify` (uploads surefire/failsafe reports on failure) |
| `secret-scan` | PR & push to `dev`, `qa`, `main` | Full-history `gitleaks` scan (`fetch-depth: 0`) |
| `codeql` | PR & push to `dev`, `qa`, `main` | CodeQL `java-kotlin` static analysis (`v4.39.5`) |
| `trivy-fs` | PR & push to `dev`, `qa`, `main` | Config & secret filesystem scan (`HIGH,CRITICAL`, honoring `.trivyignore.yaml` waivers) |
| `images` | PR & push to `dev`, `qa`, `main` | Builds & Trivy-scans service Docker images; optionally pushes to GHCR when `vars.PFOS_GHCR_ENABLED == 'true'` |
| `compose-smoke` | PR & push to `dev`, `qa`, `main` | Runs `setup.sh --ci`, `check-ports`, `make start`, verifies `/healthz`, Caddy 503 JSON envelope, and `uid 10001` secret read |
| `promotion-path` | PRs only (`qa`, `main` required) | Enforces `dev -> qa` and `qa -> main` (rejects feature branches jumping straight to `qa` or `main`) |
| `release-check` | PRs into `main` + `workflow_dispatch` | Runs `./mvnw -B -Prelease-check validate` (`RequireReleaseVersion` + `RequireReleaseDeps`) |
| `Coverity Scan` | Weekly cron + `workflow_dispatch` | Submits static analysis build when `COVERITY_SCAN_TOKEN` / `COVERITY_SCAN_EMAIL` secrets exist |

> **Trivy waivers:** Never delete or silence security findings without a time-boxed entry (`id`, `expired_at`, `statement`) in `.trivyignore.yaml`.
> **Dependabot (`dependabot.yml`):** Opens weekly PRs targeting `dev` (grouped for CodeQL and Spring). Never merge a major Postgres upgrade (`17 -> 18/19+`) without updating the `PGDATA` volume mount path (`/var/lib/postgresql/data` for PG 17 vs PG 18+) and verifying `compose-smoke`.

---

## 7. QA Promotion & Production Release Guide

Follow this exact sequence whenever promoting code to `qa` or cutting a production release to `main`.

### A. Promoting Normal Integration Work to `qa` (Testing Only)
1. Ensure `origin/dev` CI is completely green and zero blocking PRs are half-merged.
2. Open a Pull Request **`dev -> qa`** on GitHub.
3. Wait for `build-verify`, `secret-scan`, `codeql`, `trivy-fs`, `images`, `compose-smoke`, and `promotion-path` to pass green.
4. Merge using **Create a merge commit** (never squash or rebase).

### B. Cutting a Production Release (`finance-common` / Product Release -> `main`)

Because there is no private Maven registry (`PPO-24`), released shared libraries are versioned via immutable Git tags (`finance-common-vX.Y.Z`) on `main` and materialized locally/in CI via `tools/install-common.sh`.

1. **Freeze feature merges on `dev`** while preparing the release branch.
2. **Create a release branch from updated `origin/dev`:**
   ```bash
   git fetch origin
   git switch -c release/finance-common-<X.Y.Z> origin/dev
   ```
3. **Remove `-SNAPSHOT` from `shared/finance-common` (and update service/parent refs if releasing product services):**
   ```bash
   ./mvnw -B versions:set -f shared/finance-common/pom.xml \
     -DnewVersion=<X.Y.Z> \
     -DgenerateBackupPoms=false \
     -DprocessAllModules=true
   ```
   Confirm zero snapshots remain in released modules:
   ```bash
   grep -rn 'SNAPSHOT' shared/finance-common --include='pom.xml'
   # Expected: zero matches
   ```
4. **Update release notes** in `shared/finance-common/CHANGELOG.md` with `<X.Y.Z>` and date.
5. **Validate release + full test gates locally:**
   ```bash
   ./mvnw -B -Prelease-check validate
   ./mvnw -B verify
   ```
   Both must exit `0` (`BUILD SUCCESS`).
6. **Commit and push the release branch:**
   ```bash
   git add shared/finance-common
   git commit -m "chore(release): prepare finance-common <X.Y.Z> with CHANGELOG"
   git push -u origin release/finance-common-<X.Y.Z>
   ```
7. **Promote cleanly through all three branches (merge commits only):**
   - Open PR **`release/finance-common-<X.Y.Z> -> dev`** -> wait for green CI -> **Merge commit**.
   - Open PR **`dev -> qa`** -> wait for green CI + QA verification -> **Merge commit**.
   - *(If QA finds a bug, fix it via a branch into `dev` while still untagged, then re-promote `dev -> qa`.)*
   - Open PR **`qa -> main`** -> confirm **`release-check`** and **`promotion-path`** pass green -> **Merge commit**.
8. **Create and push the immutable release tag on `origin/main`:**
   ```bash
   git fetch origin
   git switch --detach origin/main
   git tag -a finance-common-v<X.Y.Z> -m "finance-common <X.Y.Z>"
   git push origin finance-common-v<X.Y.Z>
   ```
   *(If releasing containerized product services with `PFOS_GHCR_ENABLED=true`, push the product tag `v<X.Y.Z>` on `main` HEAD before image tagging runs, so CI tags `:X.Y.Z` + `:<short_sha>` cleanly without rebuilding with a SNAPSHOT tag.)*
9. **Reopen `dev` at the next `-SNAPSHOT` version (lift freeze):**
   ```bash
   git switch -c chore/finance-common-<NEXT>-snapshot origin/dev
   ./mvnw -B versions:set -f shared/finance-common/pom.xml \
     -DnewVersion=<NEXT>-SNAPSHOT \
     -DgenerateBackupPoms=false \
     -DprocessAllModules=true
   ./mvnw -B verify
   git add shared/finance-common
   git commit -m "chore(release): bump finance-common to <NEXT>-SNAPSHOT for dev"
   git push -u origin chore/finance-common-<NEXT>-snapshot
   ```
   Merge PR into `dev` (`dev` stays `-SNAPSHOT`; `qa` and `main` stay cleanly at `<X.Y.Z>`).

---

## 8. Troubleshooting Playbook

### 1. `./mvnw` fails with `RequireJavaVersion` (`[25,26)`)
- **Cause:** Active JDK is 11/17/21/27+ instead of Java 25.
- **Fix (macOS):**
  ```zsh
  export JAVA_HOME=$(/usr/libexec/java_home -v 25)
  ./mvnw -B verify
  ```

### 2. `./mvnw` fails downloading or locking `~/.m2/repository/.locks`
- **Cause:** First build ran offline without Maven Central cache, or parallel IDE Maven process holds lock.
- **Fix:** Ensure network access on the first build, wait for IDE Maven sync to finish, then run `./mvnw -B verify`. After the first green build, use `./mvnw -B -o verify`.

### 3. `curl http://127.0.0.1:8080/healthz` fails with proxy error (`Direct IP access is not allowed`)
- **Cause:** Corporate/local proxy env (`HTTP_PROXY` / `HTTPS_PROXY`) intercepts `127.0.0.1`.
- **Fix:**
  ```bash
  curl --noproxy '*' -sf http://127.0.0.1:8080/healthz
  ```

### 4. `make start` fails or hangs on `postgres` / `db-init` / `valkey` / `rabbitmq`
- **Check logs & container health:**
  ```bash
  make ps
  docker compose -f deploy/compose/compose.yaml logs db-init
  docker compose -f deploy/compose/compose.yaml logs postgres
  ```
- **Common causes & fixes:**
  - **Missing secrets:** Run `make setup` first before `make start`.
  - **Invalid secret characters:** `db-init-entrypoint.sh` requires passwords matching `^[A-Za-z0-9_-]+$`. Never hand-edit `deploy/secrets/*` with quotes, `$`, spaces, or newlines.
  - **Port `8080` already bound on laptop:** Set `EDGE_PORT=18080` in `.env` (or free port `8080`) and re-run `make check-ports && make start`.
  - **PG 18/19 image mismatch with `/var/lib/postgresql/data`:** Keep `PG_MAJOR=17` pinned unless migrating PGDATA intentionally.
  - **Corrupted first-init volume (local dev only):** Wipe volumes with `make nuke-data I_UNDERSTAND=delete-all-financial-data && make setup && make start`.

### 5. `make check-ports` fails (`unexpected published port`)
- **Cause:** A service in `deploy/compose/compose.yaml` exposed a host `ports:` binding other than `edge` (`127.0.0.1:8080 -> 8080`).
- **Fix:** Remove the host `ports:` mapping from internal databases/queues/apps; keep them on internal networks `data` / `app` and route external traffic only through `edge`.

### 6. Flyway error `must be owner` / `permission denied for schema` at runtime
- **Cause:** Application runtime credentials (`<svc>_svc`) were passed to Flyway, or code attempted DDL/TRUNCATE/UPDATE on append-only tables (`security_event`, `audit_log`).
- **Fix:** Point Flyway exclusively at `<svc>_migrator` (`pg_<svc>_migrator_password`) and keep runtime application queries on `<svc>_svc`.

### 7. RabbitMQ returns `403 ACCESS_REFUSED` when a service starts
- **Cause:** Service attempted to actively `exchange.declare` `pfos.events` / `pfos.dlx` (requires `configure`), or declared a queue outside `^pfos\.<svc>\..*`.
- **Fix:** Prefix queues strictly as `pfos.<svc>.*`, suffix DLQs with `.dlq`, and disable active declaration on shared `pfos.events` / `pfos.dlx` exchanges (`shouldDeclare = false` / passive check only).

### 8. `./mvnw -B -Prelease-check validate` fails (`RequireReleaseVersion` or `RequireReleaseDeps`)
- **Expected on `dev`:** `dev` keeps `shared/finance-common` on `<version>-SNAPSHOT`, so `release-check` intentionally fails if invoked manually on `dev`.
- **Unexpected on `qa -> main` PR:** You opened `qa -> main` before cutting the release version! Close or update the PR, cut `<X.Y.Z>` on a `release/...` branch -> `dev` -> `qa` -> `main`, and re-check.

### 9. Service build fails looking for released `finance-common:1.0.0` in `~/.m2`
- **Cause:** Clean local machine or CI runner has not installed the git-tagged release into `~/.m2/repository` (or `./mvnw` was invoked before installing `finance-common-v<version>`).
- **Fix:** Run `make build` (or `./tools/install-common.sh <version>` once `PPO-24` is merged, or checkout tag `finance-common-v1.0.0` in a temporary worktree and install `build/pfos-parent/pom.xml` + `shared/finance-common/pom.xml` `-DskipTests`). Never switch service dependencies to `-SNAPSHOT`.

### 10. `git commit` blocked by `gitleaks` (`Detect hardcoded secrets`)
- **Cause:** A real or synthetic credential-like pattern was staged outside `tests/fixtures/**`.
- **Fix:** Remove the secret immediately, move dummy test strings under `tests/fixtures/` or generate runtime test secrets dynamically in test code, rotate any real credential that was ever exposed, and never bypass the hook with `--no-verify`.

### 11. Docker build fails with `tls: failed to verify certificate` or misses JAR in `target/`
- **Cause:** A `Dockerfile` `# syntax=` header triggered an external buildx fetch through a proxy, or `.dockerignore` excluded the JAR.
- **Fix:** Omit `# syntax=` directives in Dockerfiles (use pinned `FROM <repo>:<tag>@sha256:<digest>`), ensure `mvn -B package -DskipTests` created the Spring Boot executable JAR (with `spring-boot-maven-plugin` configured in the service POM), and check `.dockerignore` keeps `**/target/*.jar`.

### 12. CI `promotion-path` fails on your PR
- **Cause:** PR opened directly from `feat/*` -> `qa`, `feat/*` -> `main`, or `dev` -> `main`.
- **Fix:** Change PR base to follow **`feat/* -> dev -> qa -> main`**.

### 13. Branch protection blocks merge even when checks passed (`qa` or `main`)
- **Cause:** Branch is behind target base ("Require branches to be up to date"), or **Squash and merge** / **Rebase and merge** was selected instead of **Create a merge commit**.
- **Fix:** Update branch from base (`dev` or `qa`) and select **Create a merge commit**.
