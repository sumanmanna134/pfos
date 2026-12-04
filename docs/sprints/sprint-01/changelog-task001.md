# Changelog — TASK-PLAT-001 (Repo + Build Skeleton)

## 1. Approach (`graphify` + `ponytail`)

1. **`graphify`:** Built the repository knowledge graph in [graphify-out/GRAPH_REPORT.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/graphify-out/GRAPH_REPORT.md) (`30` nodes, `41` edges, `7` communities, `100%` extracted) before making code changes to map dependencies between [TASK-PLAT-001.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/docs/sprints/sprint-01/TASK-PLAT-001.md), `../../../pom.xml`, `build/pfos-parent/pom.xml`, `build/canary`, and `.pre-commit-config.yaml`.
2. **`ponytail`:** Applied the smallest complete set of changes to satisfy every requirement and guard rail in [TASK-PLAT-001.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/docs/sprints/sprint-01/TASK-PLAT-001.md) without speculative abstractions, extra plugins, or unrequested services.

---

## 2. Gap Analysis (Before Changes)

| Requirement | Existing State | Gap Found |
| --- | --- | --- |
| Version spike  | Not executed; only `4.1.x` cached in `~/.m2` | Needed real verification of Boot `4.2.0`, Cloud `2026.0.0`, `springdoc 3.1.1`, Flyway, Testcontainers 2.x on JDK 25 |
| Git + pre-commit hook ( Step 2/5) | No `.git` directory; `../../../.gitleaks.toml` was 0 bytes | Needed `git init`, `../../../.gitleaks.toml` config, `pre-commit install` |
| Maven Wrapper & `.mvn`  | `../../../.mvn/wrapper` empty; `mvnw`, `mvnw.cmd`, `.mvn/maven.config` missing | Needed wrapper (`3.9.16`) with `distributionSha256Sum` and `--no-transfer-progress` |
| `../../../build/pfos-parent/pom.xml`  | Minimal properties (`java 25`, `spring-cloud 2026.0.0`, `springdoc 3.1.1`) | Missing `springdoc` & `archunit-junit5` dependencyManagement, Maven Enforcer rules, `release-check` profile, and local install |
| `../../../build/canary`  | Empty directory (referenced by root `../../../pom.xml`) | Missing `../../../pom.xml`, minimal Java class, and ArchUnit `GeneralCodingRules` test |
| Folder placeholder READMEs | `../../../shared`, `services/`, `workers/`, `frontend/`, `deploy/`, `tests/`, `tools/`, `work/` empty | Missing `../../../README.md` placeholders |
| Docs & validation  | `../../../README.md` and `CONTRIBUTING.md` 0 bytes; no `validation-results.md` | Needed build/contributing docs and verified test results |

---

## 3. Changes Made & Justifications

### 3.1 Version Spike (§3) — Temporary `spike/`, Deleted After Verification
- **What:** Verified `spring-boot-starter-webmvc`, `springdoc-openapi-starter-webmvc-ui:3.1.1`, `spring-boot-starter-flyway` (`12.11.0`) + `flyway-database-postgresql` + `postgresql` (`42.7.14`), Testcontainers `2.0.5` (`postgres:17-alpine`), and `spring-cloud-starter-gateway-server-webflux` (`2026.0.0`) on Corretto JDK `25.0.4`.
- **Justification:** Proved the candidate stack works end-to-end on JDK 25 (`BUILD SUCCESS` in `1m 45s`) so `pfos-parent` could pin `4.2.0` / `2026.0.0` / `3.1.1` without falling back to `4.1.x`. Deleted `spike/` immediately afterward per §3.

### 3.2 Maven Wrapper & Configuration
- **Files:** [mvnw](file:///Users/sumanmanna/Documents/finance_saas/pfos/mvnw), [mvnw.cmd](file:///Users/sumanmanna/Documents/finance_saas/pfos/mvnw.cmd), [maven-wrapper.properties](file:///Users/sumanmanna/Documents/finance_saas/pfos/.mvn/wrapper/maven-wrapper.properties), [maven.config](file:///Users/sumanmanna/Documents/finance_saas/pfos/.mvn/maven.config)
- **What:** Generated `only-script` wrapper (`wrapperVersion=3.3.4`) pinned to Maven `3.9.16` with `distributionSha256Sum=5af3b743dd8b876b5c45da33b676251e5f1687712644abb4ee519ca56e1d89ce`, and created `../../../.mvn/maven.config` with `--no-transfer-progress`.
- **Justification:** Satisfies §5 and D6 (tamper-evident Maven 3.9.x wrapper so builds stay reproducible even when global `mvn` differs or Maven 4 is installed) while keeping the minimal `only-script` footprint (no committed `maven-wrapper.jar`).

### 3.3 Parent POM (`../../../build/pfos-parent/pom.xml`)
- **File:** [build/pfos-parent/pom.xml](file:///Users/sumanmanna/Documents/finance_saas/pfos/build/pfos-parent/pom.xml)
- **What:**
  - Added `archunit.version` (`1.5.1`) and managed `org.springdoc:springdoc-openapi-starter-webmvc-ui` and `com.tngtech.archunit:archunit-junit5` in `<dependencyManagement>`.
  - Pinned `maven-site-plugin` (`3.22.0`) in `<pluginManagement>` and `maven-enforcer-plugin` (`3.6.3`).
  - Configured `maven-enforcer-plugin` in `validate` phase with all D4 rules: `requireMavenVersion` (`[3.9,4)`), `requireJavaVersion` (`[25,26)`), `requirePluginVersions`, `banDuplicatePomDependencyVersions`, `dependencyConvergence`, `bannedDependencies` (`junit:junit`, `commons-logging:commons-logging`, `log4j:log4j`, `javax.*:*`), and `requireNoRepositories`.
  - Added the `release-check` profile running `requireReleaseDeps` (`failWhenParentIsSnapshot=true`, `onlyWhenRelease=false`).
  - Installed `com.pfos:pfos-parent:1.0.0` to the local Maven repository (`~/.m2`).
- **Justification:**
  - Pinning `maven-site-plugin` in `<pluginManagement>` was required because `spring-boot-starter-parent:4.2.0` omits it, causing Maven's default lifecycle binding (`3.12.1`) to fail `requirePluginVersions` on first run.
  - Using `onlyWhenRelease=false` in `release-check` ensures CI on `main` fails if any dependency or parent is a `-SNAPSHOT` even before a module drops `-SNAPSHOT` itself (D3 / NFR-MNT-002).
  - Keeping `dependencyConvergence` (all rules passed) avoids loosening to `requireUpperBoundDeps` until a real Boot conflict requires it.

### 3.4 Canary Module (`../../../build/canary`)
- **Files:** [build/canary/pom.xml](file:///Users/sumanmanna/Documents/finance_saas/pfos/build/canary/pom.xml), [CanaryMarker.java](file:///Users/sumanmanna/Documents/finance_saas/pfos/build/canary/src/main/java/com/pfos/canary/CanaryMarker.java), [GeneralCodingRulesTest.java](file:///Users/sumanmanna/Documents/finance_saas/pfos/build/canary/src/test/java/com/pfos/canary/GeneralCodingRulesTest.java)
- **What:**
  - Created `com.pfos:canary:1.0.0` inheriting `com.pfos:pfos-parent:1.0.0` via `<relativePath>../pfos-parent/pom.xml</relativePath>`.
  - Added minimal `CanaryMarker` production class so compiled bytecode exists for ArchUnit and TEST-PLAT-005.
  - Added `GeneralCodingRulesTest` enforcing `NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING`, `NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS`, and `NO_CLASSES_SHOULD_USE_FIELD_INJECTION.allowEmptyShould(true)`.
- **Justification:**
  - Setting `<relativePath>../pfos-parent/pom.xml</relativePath>` lets `./mvnw -B verify` work on a clean machine without requiring a manual pre-install of `pfos-parent` first, while `pfos-parent` is also installed locally for future detached modules (D1/D3).
  - `.allowEmptyShould(true)` on `NO_CLASSES_SHOULD_USE_FIELD_INJECTION` was needed because `CanaryMarker` has no fields (ArchUnit fails `fields()` rules on empty target sets by default, while still rejecting any `@Autowired`/`@Inject` field when fields exist).

### 3.5 Repository Hygiene, Folder Placeholders & Documentation
- **Files:** [.gitleaks.toml](file:///Users/sumanmanna/Documents/finance_saas/pfos/.gitleaks.toml), [README.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/README.md), [CONTRIBUTING.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/CONTRIBUTING.md), [validation-results.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/docs/sprints/sprint-01/validation-results.md), plus placeholder `../../../README.md` files in `shared/`, `services/`, `workers/`, `frontend/`, `deploy/`, `tests/`, `tools/`, `work/`.
- **What:** Initialized Git (`main`), installed `pre-commit` (`gitleaks v8.24.2`), configured `../../../.gitleaks.toml` extending defaults with `tests/fixtures/` allow-list, wrote concise build/contributing docs, added 1-line folder placeholders per §2/§5, and logged observed test results in `validation-results.md`.
- **Justification:** Satisfies §2, §5, D6, and §11 without inventing unrequested tooling or templates.

---

## 4. Verification Summary

All details and command outputs are recorded in [validation-results.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/docs/sprints/sprint-01/validation-results.md):
- `./mvnw -B verify`: `BUILD SUCCESS` (`1.902 s`, `3/3` ArchUnit tests passed)
- `./mvnw -B -o clean verify`: `BUILD SUCCESS` (`1.359 s` warm offline baseline)
- `./mvnw -B -pl build/canary -am verify` (`TEST-PLAT-007`): `BUILD SUCCESS` (`1.200 s`)
- `./mvnw -B -Prelease-check validate`: `BUILD SUCCESS` (`0.252 s`)
- `./mvnw -B -f build/pfos-parent/pom.xml install`: `BUILD SUCCESS` (`0.651 s`)
- Negative tests `TEST-PLAT-002`, `003`, `004`, `005`, `006`: all failed loudly with the expected Enforcer, ArchUnit, and gitleaks errors, then reverted cleanly.
- `pre-commit run --all-files`: `Passed`.

---

## 5. Remaining Owner / Out-of-Repo Items

1. **Git commits & clean-clone cold build (`TEST-PLAT-001`):** `git init -b main` and staging were run, but no commits were created because `git config user.name` / `user.email` are unset. Set git identity, commit, and verify a fresh `git clone` if a clean-clone check is needed.
2. **External Notion / ADR-016:** `TASK-PLAT-001.md` references updating ADR-016 and Notion Stage 0 status; no ADR-016 file exists in `../..` in this repository, so ADR-016 remains to be updated externally.
