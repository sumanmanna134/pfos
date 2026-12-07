# TASK-PLAT-002 · Validation Results (`validation-results-task002.md`)

**Date:** 2026-12-07  
**JDK:** Amazon Corretto `25.0.4`  
**Maven:** Apache Maven Wrapper `3.10.2`  
**Parent POM:** `com.pfos:pfos-parent:1.2.0`  
**Testcontainers Postgres image:** `postgres:17-trixie@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9` (`PG_MAJOR=17`, `17.12`)

---

## 1. Full Reactor Verification (`./mvnw -B verify`)

Command run:

```bash
JAVA_HOME=/Users/sumanmanna/Library/Java/JavaVirtualMachines/corretto-25.0.4/Contents/Home ./mvnw -B verify
```

Result: **BUILD SUCCESS** (`Total time: 13.304 s`, `7/7` modules, `0` failures, `0` errors, `0` skipped)

| Module | Test Type | Class / Suite | Tests | Failures | Errors | Skipped |
|---|---|---|---|---|---|---|
| `com.pfos:finance-common-core` (`1.0.0-SNAPSHOT`) | Unit | `IdempotencyPrimitivesTest` | 2 | 0 | 0 | 0 |
| `com.pfos:finance-common-core` | Unit | `MoneyPropertyTest` (JUnit) | 1 | 0 | 0 | 0 |
| `com.pfos:finance-common-core` | Unit | `PrefixedUlidTest` | 2 | 0 | 0 | 0 |
| `com.pfos:finance-common-core` | Unit | `CommonErrorCodeConformanceTest` | 1 | 0 | 0 | 0 |
| `com.pfos:finance-common-core` | Unit | `SensitiveDataMaskerTest` | 2 | 0 | 0 | 0 |
| `com.pfos:finance-common-core` | Property (jqwik) | `MoneyPropertyTest` (jqwik) | 5 | 0 | 0 | 0 |
| `com.pfos:finance-common-core` | Unit (ArchUnit) | `CoreArchitectureTest` | 1 | 0 | 0 | 0 |
| `com.pfos:finance-common-core` | Unit (ArchUnit) | `GeneralCodingRulesTest` *(migrated from retired `build/canary`)* | 3 | 0 | 0 | 0 |
| `com.pfos:common-demo-service` (`1.0.0-SNAPSHOT`) | Unit (ArchUnit) | `DemoArchTest` | 2 | 0 | 0 | 0 |
| `com.pfos:common-demo-service` | Integration (Testcontainers PG 17.12) | `DemoContractIT` | 7 | 0 | 0 | 0 |
| `com.pfos:common-demo-service` | Integration (Testcontainers PG 17.12) | `DemoSecurityAndLoggingIT` | 4 | 0 | 0 | 0 |
| `com.pfos:common-demo-service` | Integration (Testcontainers PG 17.12) | `DemoIdempotencyIT` | 5 | 0 | 0 | 0 |

---

## 2. Release-Check Profile Verification (`./mvnw -B -Prelease-check validate`)

Command run while `finance-common` is `1.0.0-SNAPSHOT` on `dev`:

```bash
JAVA_HOME=/Users/sumanmanna/Library/Java/JavaVirtualMachines/corretto-25.0.4/Contents/Home ./mvnw -B -Prelease-check validate
```

Result: **Blocked as intended (`BUILD FAILURE`, `0.382 s`)** after `G1` (`requireReleaseVersion`) and `G2` (removing the `skip` override in [shared/finance-common/pom.xml](file:///Users/sumanmanna/Documents/finance_saas/pfos/shared/finance-common/pom.xml)):

- `Rule 0: org.apache.maven.enforcer.rules.RequireReleaseVersion failed with message: Project version must not be a SNAPSHOT on a release (qa -> main) build. This project cannot be a snapshot:com.pfos:finance-common:pom:1.0.0-SNAPSHOT`
- Note: `release-check` only triggers on PRs into `main`, so `dev` builds continue using `1.0.0-SNAPSHOT` until the `1.0.0` release cut.
