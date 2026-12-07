# TASK-PLAT-001 · Validation Results

Date: 2026-12-04  
Host: macOS (aarch64), Docker Desktop 29.7.2, Corretto JDK 25.0.4 (`25.0.4+7-LTS`)

## 1. Version Spike Results (§3)

Throwaway `spike/` reactor (`spike-webmvc` + `spike-gateway`) executed with `mvn -B -f spike/pom.xml verify` on JDK 25.0.4, then deleted per §3.

- **Decision:** All green on candidate stack (`Spring Boot 4.2.0` + `JDK 25` + `Spring Cloud 2026.0.0` + `springdoc-openapi 3.1.1`). No fallback needed.
- **Note (F3):** The throwaway spike inherited `spring-boot-starter-parent:4.2.0` directly rather than `pfos-parent`; running `pfos-parent`'s Enforcer rules (`dependencyConvergence`, `javax.*` ban) against real Spring Boot 4.2 / Spring Cloud 2026.0 / springdoc dependencies is scheduled as the first check of `TASK-PLAT-002`.
- **Verified (`spike-webmvc`):** `WebMvcSpikeTest` started Spring Boot `4.2.0` (Tomcat `11.0.27`), initialized `springdoc-openapi-starter-webmvc-ui:3.1.1`, started Testcontainers `2.0.5` (`postgres:17-alpine`, PostgreSQL `17.12`), and applied Flyway `12.11.0` migration `V1__init.sql` (`Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`).
- **Verified (`spike-gateway`):** `GatewaySpikeTest` started Spring Cloud `2026.0.0` (`spring-cloud-starter-gateway-server-webflux`) and registered route (`Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`).
- **Spike total time (with Maven Central + Docker image pull):** `1m 45s` (`BUILD SUCCESS`).

## 2. Pinned Versions (matches `../../build/pfos-parent/pom.xml` & `.pre-commit-config.yaml`)

| Component | Property / Coordinates | Pinned Version |
| --- | --- | --- |
| JDK | `java.version` / `maven.compiler.release` | `25` |
| Spring Boot Parent | `org.springframework.boot:spring-boot-starter-parent` | `4.2.0` |
| Spring Cloud BOM | `spring-cloud.version` | `2026.0.0` |
| springdoc-openapi | `springdoc.version` | `3.1.1` |
| ArchUnit JUnit 5 | `archunit.version` | `1.5.1` |
| Maven Wrapper | `wrapperVersion` / `distributionUrl` | `3.3.4` / Maven `3.9.16` |
| Maven Enforcer Plugin | `org.apache.maven.plugins:maven-enforcer-plugin` | `3.6.3` |
| Maven Site Plugin | `org.apache.maven.plugins:maven-site-plugin` | `3.22.0` |
| gitleaks pre-commit | `../../.pre-commit-config.yaml` (`rev`) | `v8.30.0` |

## 3. Acceptance & Negative Tests (§7)

- **TEST-PLAT-001 (fresh clone + cold/warm build baseline):**
  - `Verified (cold clone):` Cloned `main` into `/tmp/pfos-plat001-check` and ran `./mvnw -B verify -Dmaven.repo.local=/tmp/m2-empty` on Corretto JDK `25.0.4` -> `BUILD SUCCESS` (`Total time: 27.432 s`: `pfos-parent` `3.002 s`, `canary` `18.015 s`, `pfos-root` `0.000 s`, `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`). Temp clone and repo deleted after verification.
  - `Verified (warm offline install from root):` `./mvnw -B -o install` -> `BUILD SUCCESS` (`Total time: 1.398 s`, installs `pfos-parent:1.0.0`, `canary:1.0.0`, `pfos-root:1.0.0`).
  - `Verified (warm offline clean verify):` `./mvnw -B -o clean verify` -> `BUILD SUCCESS` (`1.466 s`, `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`).
- **TEST-PLAT-002 (wrong JDK check):**
  - `Verified:` `JAVA_HOME=.../openjdk/27.0.1.1/... ./mvnw -B validate` failed (`EXIT_CODE=1`) with `Rule 1: org.apache.maven.enforcer.rules.version.RequireJavaVersion failed ... version 27.0.1-1 which is not in the allowed range [25,26)` (tested with JDK 27 since JDK 21 is not installed on this machine).
- **TEST-PLAT-003 (`junit:junit` banned dependency):**
  - `Verified:` Adding `junit:junit:4.13.2` to `build/canary/pom.xml` failed (`EXIT=1`) with `Rule 5: ... BannedDependencies failed ... junit:junit:jar:4.13.2 <--- banned via the exclude/include list`. Reverted after check.
- **TEST-PLAT-004 (unpinned plugin):**
  - `Verified:` Adding `org.openapitools:openapi-generator-maven-plugin` without `<version>` to `build/canary/pom.xml` failed (`EXIT=1`) with `Rule 2: ... RequirePluginVersions failed`. Reverted after check.
- **TEST-PLAT-005 (`System.out.println` ArchUnit failure):**
  - `Verified:` Adding `System.out.println("violation")` to `CanaryMarker.status()` failed (`EXIT=1`) in `GeneralCodingRulesTest.noStandardStreams`: `Method <com.pfos.canary.CanaryMarker.status()> gets field <java.lang.System.out> in (CanaryMarker.java:12)`. Reverted after check.
- **TEST-PLAT-006 (gitleaks blocks real `git commit` with fake AWS key):**
  - `Verified:` Staged a temp file containing a synthetic base32 `AKIA...` test pattern (`[A-Z2-7]{16}` after `AKIA`) and ran `git commit -m "test: planted secret"` -> `.git/hooks/pre-commit` (`gitleaks v8.30.0`) blocked the commit (`COMMIT_EXIT=1`, `RuleID: aws-access-token`, `leaks found: 1`). (`AKIAIOSFODNN7EXAMPLE` is allowlisted by gitleaks defaults, and `v8.30` requires base32 `[A-Z2-7]{16}` after `AKIA`.) Temp file unstaged and deleted.
  - `Verified:` `pre-commit run --all-files` on clean repository -> `Detect hardcoded secrets...Passed`.
- **TEST-PLAT-007 (isolated module build):**
  - `Verified:` `./mvnw -B -pl build/canary -am verify` -> `BUILD SUCCESS` (`1.200 s`, `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`).
- **TEST-PLAT-008 (versions match):**
  - `Verified:` Properties in `../../build/pfos-parent/pom.xml` and `.pre-commit-config.yaml` match Section 2 above.
- **Additional check:**
  - `Verified:` `./mvnw -B -Prelease-check validate` -> `BUILD SUCCESS` (`0.252 s`, `RequireReleaseDeps passed`).
