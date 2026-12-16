# `tools/` — Developer & Automation Scripts

Utilities for setting up a local PFOS environment, installing shared artifacts, building service images, validating security constraints, and running local static analysis.

---

## Quick Reference

| Script | Purpose | When to Run | How to Run |
|---|---|---|---|
| `tools/bootstrap.py` | **One-click full local setup & Compose lifecycle** (`up`, `dev`, `down`, `destroy`, `pass` across macOS, Linux, Windows) | First-time onboarding, starting all/specific Compose services, running/IDE-prepping host Spring Boot services, or resetting the local stack | `python3 tools/bootstrap.py [up \| dev \| down \| destroy --yes]` |
| `tools/setup.sh` | Generate `deploy/secrets/`, `rabbitmq-definitions.json`, and `.env` | Automatically via `bootstrap.py` or `make setup`; re-run after new secrets are added | `./tools/setup.sh` (`--ci` in CI runners) or `make setup` |
| `tools/install-common.sh` | Install pinned released `finance-common` tag into `~/.m2` | Before building/testing services, or via `make test` / `make build` | `./tools/install-common.sh [version]` |
| `tools/docker/build-images.sh` | Build Docker images for every `services/*` JAR | After `mvnw package` when testing or starting containers (`make build`) | `./tools/docker/build-images.sh [tag]` |
| `tools/check-ports.sh` | Verify only `edge` binds a host port (`127.0.0.1:8080`) | Before starting Compose, and in CI after changing `deploy/compose/compose.yaml` | `./tools/check-ports.sh [compose-file]` or `make check-ports` |
| `tools/sonar-local.sh` | Run local Maven + SonarQube analysis (optional) | Before pushing a PR if a local SonarQube server is running | `./tools/sonar-local.sh` |

---

## Script Details

### 1. `tools/bootstrap.py` — One-Click Cross-Platform Setup & Stack Lifecycle
- **Compose files managed:**
  - `deploy/compose/compose.yaml` — Core infrastructure (`postgres`, `db-init`, `valkey`, `rabbitmq`, `edge`) and `services/*` containers (only `edge` binds `127.0.0.1:8080`).
  - `deploy/compose/compose.dev.yaml` — Optional local IDE override exposing `postgres` (`5432`), `valkey` (`6379`), and `rabbitmq` (`5672` / `15672`) on `127.0.0.1` (`--dev-ports`).
  - `deploy/compose/compose.sonar.yaml` — Local SonarQube server on `127.0.0.1:9000` (started by default during `up`; skip with `--skip-sonar`).
- **What `up` (default) does:**
  1. Checks prerequisites (`git`, `bash`, Docker Engine & Compose v2, JDK 25, `pre-commit`) and **auto-installs missing tools** across macOS (`brew`), Windows (`winget`/`scoop`/`pip`), and Linux (`apt`/`dnf`/`pacman`/`pipx`/Temurin 25 Adoptium tarball to `~/.jdks/temurin-25`), plus starts Docker Desktop/systemd if stopped (disable with `--no-install`).
  2. Installs `.git/hooks/pre-commit` (`gitleaks`) if `pre-commit` is installed.
  3. Runs `tools/setup.sh` to generate secrets and `.env`.
  4. Installs the released `finance-common` tag into `~/.m2/repository`.
  5. Runs `./mvnw -B verify` (or `mvnw.cmd -B verify` on Windows).
  6. Builds `pfos-*` Docker images from `services/*/target/*.jar`.
  7. Runs the port exposure policy check (`compose.yaml` only: `edge` on `127.0.0.1:8080`).
  8. Starts **all** Compose containers across profiles (`--profile '*' up -d --wait`) and verifies `http://127.0.0.1:8080/healthz` -> `ok`.
- **When to run:** First-time onboarding on macOS, Linux, or Windows (requires Git for Windows `bash.exe` or WSL2 on Windows), bringing all containers up/down together, or wiping a local stack clean (`destroy`).
- **How to run:**
  ```bash
  # Setup + test + build images + start ALL containers (default command: up)
  python3 tools/bootstrap.py
  python3 tools/bootstrap.py up --services identity     # Build & start only specific service(s) + dependencies
  python3 tools/bootstrap.py up --dev-ports    # Also bind 5432/6379/5672/15672 on 127.0.0.1 for IDE debugging

  # Local host / IntelliJ dev mode (exposes Postgres 127.0.0.1:5432, stops Docker edge/app to free 8080, runs with ./deploy/secrets/)
  python3 tools/bootstrap.py dev               # Run every discovered services/* app locally via spring-boot:run
  python3 tools/bootstrap.py dev identity      # Run only identity-service locally
  python3 tools/bootstrap.py dev --ide-only    # Prepare Postgres (5432) + ~/.m2 common + print IntelliJ Run args
  python3 tools/bootstrap.py dev --all-dev-ports  # Also expose Valkey (6379) and RabbitMQ (5672/15672) on localhost

  # Stop & remove containers and networks (keeps DB/Valkey/RabbitMQ volumes & secrets)
  python3 tools/bootstrap.py down

  # Tear down containers, networks, persistent volumes, and local pfos-* images
  python3 tools/bootstrap.py destroy
  python3 tools/bootstrap.py destroy --yes --purge-secrets  # Also wipe .env and deploy/secrets/

  # Generate a random password (printed to console and saved to .env)
  python3 tools/bootstrap.py pass generate "SONAR_PASSWORD" --length 12
  make pass KEY=SONAR_PASSWORD LENGTH=12

  # Windows PowerShell / cmd
  py -3 tools/bootstrap.py

  # Other flags for `up`
  python3 tools/bootstrap.py --check-only      # Read-only prerequisite & config check
  python3 tools/bootstrap.py --no-install      # Fail instead of auto-installing missing tools
  python3 tools/bootstrap.py --install-tools   # Explicitly enable missing-tool installation (default on `up`)
  python3 tools/bootstrap.py --skip-tests      # Package without running Testcontainers/tests
  python3 tools/bootstrap.py --offline         # Pass -o to Maven once ~/.m2 is populated
  python3 tools/bootstrap.py --no-start        # Build & check ports without starting Compose
  python3 tools/bootstrap.py --skip-sonar      # Skip starting local SonarQube container
  python3 tools/bootstrap.py --skip-hooks      # Skip pre-commit hook installation
  python3 tools/bootstrap.py --verify-hooks    # Also run `pre-commit run --all-files`
  python3 tools/bootstrap.py --ci              # Forward --ci to tools/setup.sh
  ```

---

### 2. `tools/setup.sh` — Local Secrets, RabbitMQ Definitions & `.env`
- **What it does:**
  - Checks Docker memory (`>= 6 GB`), free disk space (`>= 10 GB`), and macOS FileVault status (unless `--ci` is passed).
  - Idempotently creates random base64url passwords under `deploy/secrets/` (`chmod 700` dir; `600` on macOS, `644` elsewhere) for Postgres superuser, `*_svc`, `*_migrator`, `pg_backup_svc_password`, Valkey, and RabbitMQ users.
  - Renders `deploy/secrets/rabbitmq-definitions.json` from `deploy/rabbitmq/definitions.template.json` using SHA-256 salted password hashes when missing or when the template is newer.
  - Copies `.env.example` to `.env` if `.env` does not exist.
- **When to run:** Once after cloning (safe to re-run — never overwrites existing secrets or `.env`), whenever `deploy/rabbitmq/definitions.template.json` or secret lists change, or in CI before `make start`.
- **How to run:**
  ```bash
  make setup            # Interactive developer mode
  ./tools/setup.sh --ci # Non-interactive CI mode (skips laptop RAM/disk/FileVault warnings)
  ```

---

### 3. `tools/install-common.sh` — Install Released `finance-common` Tag
- **What it does:**
  - Reads `<finance-common.release.version>` from `build/pfos-parent/pom.xml` (or accepts an explicit version argument).
  - Refuses `-SNAPSHOT` versions so `services/*` always compile against an immutable Git release tag (`finance-common-v<version>`).
  - Resolves `refs/tags/finance-common-v<version>^{commit}` and verifies all three artifacts (`finance-common-core`, `finance-common-spring-boot-starter`, `finance-common-test`) plus `~/.m2/repository/com/pfos/.finance-common-<version>.tag-sha`. If any artifact or marker is missing or mismatched, it reinstalls from a temporary detached Git worktree at the tag and writes the `.tag-sha` marker.
- **When to run:** Automatically invoked by `make build`, `make test`, CI jobs, and `tools/bootstrap.py`. Run manually only if you cleared `~/.m2` and want to run bare `./mvnw` directly on a single service.
- **How to run:**
  ```bash
  ./tools/install-common.sh        # Uses version in build/pfos-parent/pom.xml
  ./tools/install-common.sh 1.0.0  # Installs explicit tag finance-common-v1.0.0
  ```

---

### 4. `tools/docker/build-images.sh` — Service Docker Image Builder
- **What it does:**
  - Scans `services/*/pom.xml`, locates the built executable JAR in `services/*/target/` (excluding `-sources`, `-javadoc`, `-tests`, and `plain` JARs), and runs `docker buildx build --load` with shared `deploy/docker/java-service.Dockerfile`.
  - Tags each image `pfos-<service>:<tag>` with OCI metadata labels (`VERSION`, `VCS_REF`).
- **When to run:** Automatically invoked by `make build`, CI (`images` & `compose-smoke`), and `tools/bootstrap.py`. Re-run after rebuilding a service JAR (`./mvnw -B package -DskipTests`) before restarting its container.
- **How to run:**
  ```bash
  ./tools/docker/build-images.sh 0.1.0-dev  # Matches PFOS_VERSION in .env
  make build                                # Runs install-common + mvn package + build-images.sh
  ```

---

### 5. `tools/check-ports.sh` — Host Port Exposure Guard
- **What it does:**
  - Renders the full Compose config (`docker compose --profile '*' config --format json`) and fails if **any** service other than `edge` publishes a host port, or if `edge` does not bind `EDGE_BIND:EDGE_PORT -> 8080` (default `127.0.0.1:8080`).
- **When to run:** Before starting the stack (`make check-ports`), after editing `deploy/compose/compose.yaml`, and automatically inside `tools/bootstrap.py` and CI `compose-smoke`.
- **How to run:**
  ```bash
  make check-ports
  ./tools/check-ports.sh deploy/compose/compose.yaml
  ```

---

### 6. `tools/sonar-local.sh` — Local SonarQube Scan
- **What it does:**
  - Loads `.env.sonar` and `.env` if present, detects JDK 25, and runs `./mvnw -B verify org.sonarsource.scanner.maven:sonar-maven-plugin:5.9.0.7382:sonar`.
  - Gracefully exits `0` (skips) if `SONAR_TOKEN` is unset or `SONAR_HOST_URL` (default `http://127.0.0.1:9000`) is unreachable.
- **When to run:** Optional — before pushing feature branches or PRs when you want local SonarQube metrics/issues before CI review.
- **How to run:**
  ```bash
  # Configure SONAR_TOKEN (and optional SONAR_PROJECT_KEY / SONAR_HOST_URL) in .env.sonar, then:
  make sonar-up      # Starts SonarQube on 127.0.0.1:9000
  make sonar-scan    # Runs ./tools/sonar-local.sh
  ```
