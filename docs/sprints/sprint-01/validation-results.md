# TASK-PLAT-001 · Validation Results

Date: 2026-12-04  
Host: macOS (aarch64), Docker Desktop 29.7.2, Corretto JDK 25.0.4 (`25.0.4+7-LTS`)

## 1. Version Spike Results (§3)

Throwaway `spike/` reactor (`spike-webmvc` + `spike-gateway`) executed with `mvn -B -f spike/pom.xml verify` on JDK 25.0.4, then deleted per §3.

- **Decision:** All green on candidate stack (`Spring Boot 4.2.0` + `JDK 25` + `Spring Cloud 2026.0.0` + `springdoc-openapi 3.1.1`). No fallback needed.
- **Verified (`spike-webmvc`):** `WebMvcSpikeTest` started Spring Boot `4.2.0` (Tomcat `11.0.27`), initialized `springdoc-openapi-starter-webmvc-ui:3.1.1`, started Testcontainers `2.0.5` (`postgres:17-alpine`, PostgreSQL `17.12`), and applied Flyway `12.11.0` migration `V1__init.sql` (`Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`).
- **Verified (`spike-gateway`):** `GatewaySpikeTest` started Spring Cloud `2026.0.0` (`spring-cloud-starter-gateway-server-webflux`) and registered route (`Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`).
- **Spike total time (with Maven Central + Docker image pull):** `1m 45s` (`BUILD SUCCESS`).

## 2. Pinned Versions (matches `build/pfos-parent/pom.xml`)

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
| gitleaks pre-commit | `.pre-commit-config.yaml` (`rev`) | `v8.24.2` |

## 3. Acceptance & Negative Tests (§7)

- **TEST-PLAT-001 (build verify & baseline timing):**
  - `Verified:` `./mvnw -B verify` -> `BUILD SUCCESS` (`1.902 s`, `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`).
  - `Verified:` `./mvnw -B -o clean verify` (warm offline baseline) -> `BUILD SUCCESS` (`1.359 s`, `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`).
  - `Note:` Cold empty-`~/.m2` build and fresh `git clone` were not run after `git init` because `git config user.name` / `user.email` are unset (no commits created yet).
- **TEST-PLAT-002 (wrong JDK check):**
  - `Verified:` `JAVA_HOME=.../openjdk/27.0.1.1/... ./mvnw -B validate` failed (`EXIT_CODE=1`) with `Rule 1: org.apache.maven.enforcer.rules.version.RequireJavaVersion failed ... version 27.0.1-1 which is not in the allowed range [25,26)` (tested with JDK 27 since JDK 21 is not installed on this machine).
- **TEST-PLAT-003 (`junit:junit` banned dependency):**
  - `Verified:` Adding `junit:junit:4.13.2` to `build/canary/pom.xml` failed (`EXIT=1`) with `Rule 5: ... BannedDependencies failed ... junit:junit:jar:4.13.2 <--- banned via the exclude/include list`. Reverted after check.
- **TEST-PLAT-004 (unpinned plugin):**
  - `Verified:` Adding `org.openapitools:openapi-generator-maven-plugin` without `<version>` to `build/canary/pom.xml` failed (`EXIT=1`) with `Rule 2: ... RequirePluginVersions failed`. Reverted after check.
- **TEST-PLAT-005 (`System.out.println` ArchUnit failure):**
  - `Verified:` Adding `System.out.println("violation")` to `CanaryMarker.status()` failed (`EXIT=1`) in `GeneralCodingRulesTest.noStandardStreams`: `Method <com.pfos.canary.CanaryMarker.status()> gets field <java.lang.System.out> in (CanaryMarker.java:12)`. Reverted after check.
- **TEST-PLAT-006 (gitleaks blocks fake AWS key):**
  - `Verified:` Staging `.tmp-secret-test.txt` with a synthetic 20-character `AKIA...` test pattern and running `pre-commit run --files .tmp-secret-test.txt` failed (`EXIT=1`, `RuleID: aws-access-token`, `leaks found: 1`). (`AKIAIOSFODNN7EXAMPLE` is ignored by gitleaks' built-in doc-example allowlist.) Temp file removed after check.
  - `Verified:` `pre-commit run --all-files` on clean repository -> `Detect hardcoded secrets...Passed`.
- **TEST-PLAT-007 (isolated module build):**
  - `Verified:` `./mvnw -B -pl build/canary -am verify` -> `BUILD SUCCESS` (`1.200 s`, `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`).
- **TEST-PLAT-008 (versions match):**
  - `Verified:` Properties in `build/pfos-parent/pom.xml` match the table in Section 2 above.
- **Additional checks:**
  - `Verified:` `./mvnw -B -f build/pfos-parent/pom.xml install` -> `BUILD SUCCESS` (`0.651 s`, installed `com.pfos:pfos-parent:1.0.0` to local `~/.m2`).
  - `Verified:` `./mvnw -B -Prelease-check validate` -> `BUILD SUCCESS` (`0.252 s`, `RequireReleaseDeps passed`).
