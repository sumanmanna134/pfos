# Changelog — TASK-PLAT-001 (Repo + Build Skeleton)

## 1. Approach (`graphify` + `ponytail`)

1. **`graphify`:** Built the repository knowledge graph in [GRAPH_REPORT.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/graphify-out/GRAPH_REPORT.md) (`30` nodes, `41` edges, `7` communities, `100%` extracted) before making code changes to map dependencies between [TASK-PLAT-001.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/docs/sprints/sprint-01/TASK-PLAT-001.md), [pom.xml](file:///Users/sumanmanna/Documents/finance_saas/pfos/pom.xml), [build/pfos-parent/pom.xml](file:///Users/sumanmanna/Documents/finance_saas/pfos/build/pfos-parent/pom.xml), `build/canary`, and [.pre-commit-config.yaml](file:///Users/sumanmanna/Documents/finance_saas/pfos/.pre-commit-config.yaml).
2. **`ponytail`:** Applied the smallest complete set of changes to satisfy every requirement and guard rail in [TASK-PLAT-001.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/docs/sprints/sprint-01/TASK-PLAT-001.md) without speculative abstractions, extra plugins, or unrequested services.

---

## 2. Gap Analysis (Before Changes)

| Requirement | Existing State | Gap Found |
| --- | --- | --- |
| Version spike (§3) | Not executed; only `4.1.x` cached in `~/.m2` | Needed real verification of Boot `4.2.0`, Cloud `2026.0.0`, `springdoc 3.1.1`, Flyway, Testcontainers 2.x on JDK 25 |
| Git + pre-commit hook (D6, Step 2/5) | No `.git` directory; `.gitleaks.toml` was 0 bytes | Needed `git init`, `.gitleaks.toml` config, `pre-commit install`, updated `gitleaks` rev, and commit verification |
| Maven Wrapper & `.mvn` (§5, D6) | `.mvn/wrapper/` empty; `mvnw`, `mvnw.cmd`, `.mvn/maven.config` missing | Needed wrapper (`3.9.16`) with `distributionSha256Sum` and `--no-transfer-progress` |
| `pom.xml` + `build/pfos-parent/pom.xml` (D1–D5) | Minimal properties in parent; root omitted `build/pfos-parent` module | Missing `springdoc` & `archunit-junit5` dependencyManagement, Enforcer rules, `release-check` profile, and parent module wiring |
| `build/canary/` (D5) | Empty directory (referenced by root `pom.xml`) | Missing `pom.xml`, minimal Java class, and ArchUnit `GeneralCodingRules` test |
| Folder placeholder READMEs (§2, §5) | `shared/`, `services/`, `workers/`, `frontend/`, `deploy/`, `tests/`, `tools/`, `work/` empty | Missing `README.md` placeholders |
| Docs & validation (§1, §6, §11) | `README.md` and `CONTRIBUTING.md` 0 bytes; no `validation-results.md` | Needed build/contributing docs and verified test results |

---

## 3. Changes Made & Justifications

### 3.1 Version Spike (§3) — Temporary `spike/`, Deleted After Verification
- **What:** Verified `spring-boot-starter-webmvc`, `springdoc-openapi-starter-webmvc-ui:3.1.1`, `spring-boot-starter-flyway` (`12.11.0`) + `flyway-database-postgresql` + `postgresql` (`42.7.14`), Testcontainers `2.0.5` (`postgres:17-alpine`), and `spring-cloud-starter-gateway-server-webflux` (`2026.0.0`) on Corretto JDK `25.0.4`.
- **Justification:** Proved the candidate stack works end-to-end on JDK 25 (`BUILD SUCCESS` in `1m 45s`) so `pfos-parent` could pin `4.2.0` / `2026.0.0` / `3.1.1` without falling back to `4.1.x`. Deleted `spike/` immediately afterward per §3.
- **Follow-up (F3):** Because the spike inherited `spring-boot-starter-parent:4.2.0` directly rather than `pfos-parent`, validating `pfos-parent`'s `dependencyConvergence` and `javax.*` ban against Spring Boot 4.2 / Spring Cloud 2026.0 / springdoc dependencies is deferred to the first check of `TASK-PLAT-002`.

### 3.2 Maven Wrapper & Configuration
- **Files:** [mvnw](file:///Users/sumanmanna/Documents/finance_saas/pfos/mvnw), [mvnw.cmd](file:///Users/sumanmanna/Documents/finance_saas/pfos/mvnw.cmd), [maven-wrapper.properties](file:///Users/sumanmanna/Documents/finance_saas/pfos/.mvn/wrapper/maven-wrapper.properties), [maven.config](file:///Users/sumanmanna/Documents/finance_saas/pfos/.mvn/maven.config)
- **What:** Generated `only-script` wrapper (`wrapperVersion=3.3.4`) pinned to Maven `3.9.16` with `distributionSha256Sum=5af3b743dd8b876b5c45da33b676251e5f1687712644abb4ee519ca56e1d89ce`, and created `.mvn/maven.config` with `--no-transfer-progress`.
- **Justification:** Satisfies §5 and D6 (tamper-evident Maven 3.9.x wrapper so builds stay reproducible even when global `mvn` differs or Maven 4 is installed) while keeping the minimal `only-script` footprint (no committed `maven-wrapper.jar`).

### 3.3 Root & Parent POMs (`pom.xml`, `build/pfos-parent/pom.xml`)
- **Files:** [pom.xml](file:///Users/sumanmanna/Documents/finance_saas/pfos/pom.xml), [build/pfos-parent/pom.xml](file:///Users/sumanmanna/Documents/finance_saas/pfos/build/pfos-parent/pom.xml)
- **What:**
  - Added `<module>build/pfos-parent</module>` before `<module>build/canary</module>` in root `pom.xml` (F5).
  - Added `archunit.version` (`1.5.1`) and managed `org.springdoc:springdoc-openapi-starter-webmvc-ui` and `com.tngtech.archunit:archunit-junit5` in `<dependencyManagement>`.
  - Pinned `maven-site-plugin` (`3.22.0`) in `<pluginManagement>` and `maven-enforcer-plugin` (`3.6.3`).
  - Configured `maven-enforcer-plugin` in `validate` phase with all D4 rules: `requireMavenVersion` (`[3.9,4)`), `requireJavaVersion` (`[25,26)`), `requirePluginVersions`, `banDuplicatePomDependencyVersions`, `dependencyConvergence`, `bannedDependencies` (`junit:junit`, `commons-logging:commons-logging`, `log4j:log4j`, `javax.*:*`), and `requireNoRepositories`.
  - Added the `release-check` profile running `requireReleaseDeps` (`failWhenParentIsSnapshot=true`, `onlyWhenRelease=false`).
- **Justification:**
  - Including `build/pfos-parent` as a module in `pfos-root` ensures `./mvnw install` from the repo root installs `pfos-parent:1.0.0` automatically while still keeping `pfos-parent` separate from the aggregator POM (preserving `finance-common`'s independent version line per D1).
  - Pinning `maven-site-plugin` in `<pluginManagement>` was required because `spring-boot-starter-parent:4.2.0` omits it, causing Maven's default lifecycle binding (`3.12.1`) to fail `requirePluginVersions`.
  - Using `onlyWhenRelease=false` in `release-check` ensures CI on `main` fails if any dependency or parent is a `-SNAPSHOT` even before a module drops `-SNAPSHOT` itself (D3 / NFR-MNT-002).

### 3.4 Canary Module (`build/canary/`)
- **Files:** [build/canary/pom.xml](file:///Users/sumanmanna/Documents/finance_saas/pfos/build/canary/pom.xml), [CanaryMarker.java](file:///Users/sumanmanna/Documents/finance_saas/pfos/build/canary/src/main/java/com/pfos/canary/CanaryMarker.java), [GeneralCodingRulesTest.java](file:///Users/sumanmanna/Documents/finance_saas/pfos/build/canary/src/test/java/com/pfos/canary/GeneralCodingRulesTest.java)
- **What:**
  - Created `com.pfos:canary:1.0.0` inheriting `com.pfos:pfos-parent:1.0.0` via `<relativePath>../pfos-parent/pom.xml</relativePath>`.
  - Added minimal `CanaryMarker` production class so compiled bytecode exists for ArchUnit and TEST-PLAT-005.
  - Added `GeneralCodingRulesTest` enforcing `NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING`, `NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS`, and `NO_CLASSES_SHOULD_USE_FIELD_INJECTION.allowEmptyShould(true)`.
- **Justification:**
  - Setting `<relativePath>../pfos-parent/pom.xml</relativePath>` lets `./mvnw -B verify` work on a clean machine without requiring a manual pre-install of `pfos-parent` first (D1/D3).
  - `.allowEmptyShould(true)` on `NO_CLASSES_SHOULD_USE_FIELD_INJECTION` was needed because `CanaryMarker` has no fields (ArchUnit fails `fields()` rules on empty target sets by default, while still rejecting any `@Autowired`/`@Inject` field when fields exist).

### 3.5 Repository Hygiene, Folder Placeholders, Git & Documentation
- **Files:** [.gitignore](file:///Users/sumanmanna/Documents/finance_saas/pfos/.gitignore), [.pre-commit-config.yaml](file:///Users/sumanmanna/Documents/finance_saas/pfos/.pre-commit-config.yaml), [.gitleaks.toml](file:///Users/sumanmanna/Documents/finance_saas/pfos/.gitleaks.toml), [README.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/README.md), [CONTRIBUTING.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/CONTRIBUTING.md), [validation-results.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/docs/sprints/sprint-01/validation-results.md), plus placeholder `README.md` files in `shared/`, `services/`, `workers/`, `frontend/`, `deploy/`, `tests/`, `tools/`, `work/`.
- **What & Justification:**
  - Removed `docs/` from `.gitignore` while keeping `graphify-out/` ignored (F1) so `TASK-PLAT-001.md`, `validation-results.md`, and `changelog-task001.md` are tracked in Git.
  - Kept all Sprint 1 task evidence in a single location under `docs/sprints/sprint-01/` (F6) rather than duplicating into `work/`.
  - Initialized Git (`main`), set repo-local `user.name` / `user.email`, installed `pre-commit`, ran `pre-commit autoupdate` (`gitleaks v8.24.2` → `v8.30.0`, F4), configured `.gitleaks.toml` with `tests/fixtures/` allow-list, and committed the repository skeleton.

---

## 4. Verification Summary

Full command outputs and timings are recorded in [validation-results.md](file:///Users/sumanmanna/Documents/finance_saas/pfos/docs/sprints/sprint-01/validation-results.md):
- **Cold clean-clone (`TEST-PLAT-001`):** Cloned `main` to `/tmp/pfos-plat001-check` and ran `./mvnw -B verify -Dmaven.repo.local=/tmp/m2-empty` -> `BUILD SUCCESS` (`27.432 s`, `3/3` ArchUnit tests passed).
- **Warm offline install from root:** `./mvnw -B -o install` -> `BUILD SUCCESS` (`1.398 s`).
- **Isolated build (`TEST-PLAT-007`):** `./mvnw -B -pl build/canary -am verify` -> `BUILD SUCCESS` (`1.200 s`).
- **Release check profile:** `./mvnw -B -Prelease-check validate` -> `BUILD SUCCESS` (`0.252 s`).
- **Negative tests:** `TEST-PLAT-002` (wrong JDK 27), `TEST-PLAT-003` (`junit:junit`), `TEST-PLAT-004` (unpinned plugin), `TEST-PLAT-005` (`System.out.println`), and `TEST-PLAT-006` (real `git commit` with synthetic base32 `AKIA...` key) all failed loudly and were reverted/cleaned up.
- **`pre-commit run --all-files`:** `Passed` (`gitleaks v8.30.0`).

---

## 5. External / Follow-up Items

1. **External Notion / ADR-016:** `TASK-PLAT-001.md` references updating ADR-016 and Notion Stage 0 status; no ADR-016 file exists in `docs/` in this repository, so ADR-016 remains external.
2. **Real Spring stack Enforcer check (`TASK-PLAT-002`):** Verify `dependencyConvergence` and the `javax.*` ban in `pfos-parent` against real Spring Boot 4.2 / Spring Cloud 2026.0 / springdoc dependencies as the first check of `TASK-PLAT-002`.
