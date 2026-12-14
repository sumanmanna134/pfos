# Personal Finance OS (PFOS)

[![Coverity Scan Build Status](https://scan.coverity.com/projects/33431/badge.svg)](https://scan.coverity.com/projects/sumanmanna134-pfos)

Monorepo for Personal Finance OS.

## Build & Verification

### Prerequisites

- **JDK 25** (enforced by Maven Enforcer `[25,26)`)
- **Maven 3.9.x** via the included wrapper (`./mvnw`), with SHA-256 verification enabled in `.mvn/wrapper/maven-wrapper.properties`

### Commands

```bash
# Full build and verification
./mvnw -B verify

# Offline build (works after the first build populates ~/.m2)
./mvnw -B -o verify

# Build a single module in isolation (NFR-MNT-001 pattern)
./mvnw -B -pl build/canary -am verify

# Release dependency check (enforced on main in CI)
./mvnw -B -Prelease-check validate
```

## Sonar Setup
create  `.env.sonar` in root directory
after UI setup, use username (admin)/password(admin) default credentials, and generate password using `make pass KEY=SONAR_PASSWORD LENGTH=12`, it will set in .env file, use this password in ui.
in sonar UI, create project, `pfos` and create sonar token. and paste 

```
SONAR_HOST_URL=http://127.0.0.1:9000
SONAR_TOKEN= GENERATED_TOKEN
SONAR_PROJECT_KEY=pfos
```

> **Note:** The first build requires internet access to Maven Central. Subsequent builds work offline with `-o`. Always use `./mvnw` rather than a globally installed Maven 4.x.

## Repository Layout

- `build/pfos-parent/` — Shared Maven parent POM (versions, plugin management, Enforcer rules)
- `build/canary/` — Proof-of-build canary module with ArchUnit general coding rules
- `shared/` — Shared internal libraries (`finance-common` in TASK-PLAT-002)
- `services/` — Spring Boot backend microservices and API gateway
- `workers/` — Background and Python worker services
- `frontend/` — Web frontend application
- `deploy/` — Local Compose and deployment manifests
- `tests/` — Cross-service integration and contract test suites
- `tools/` — Developer utilities and scripts
- `work/` — Scratch and draft workspaces
- `docs/` — Architecture, ADRs, and sprint task specifications
