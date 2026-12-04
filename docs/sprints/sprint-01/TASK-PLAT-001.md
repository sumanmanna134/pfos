# TASK-PLAT-001 · Repo + build skeleton — design and implementation plan

> **Status:** READY FOR REVIEW (design only, 2026-12-04). No code until Stage 0 is approved; this page is step 4–5 of the per-task workflow (16 §2).\
> &#x20;**Sprint:** S1 · **Estimate:** 4–5 h · **Depends on:** nothing · **Blocks:** TASK-PLAT-002 (common package), TASK-PLAT-003 (Compose), TASK-PLAT-004 (CI), TASK-AUTH-001/002.\
> &#x20;**Notion:** Personal Finance OS — Stage 0 Specification › Sprint 1 · Task designs › TASK-PLAT-001 (published first, 2026-12-04).\
> &#x20;**Traceability:** NFR-MNT-001 (each module builds alone), NFR-MNT-002 (no SNAPSHOT deps on `main`, Enforcer), NFR-SEC-002 (no secrets in Git, gitleaks), NFR-COR-001 groundwork (ArchUnit wired in), ADR-016 (build, versions, repository), US-PLAT-001 (one-command start, partly).

## 1. Goal and the check that proves it

**Goal:** a repository anyone can clone and build with one command, with versions pinned and build rules that fail loudly.

**Done when (observable):**

1. On a clean clone with JDK 25, `./mvnw -B verify` prints `BUILD SUCCESS`.
2. Each guard rail fails on purpose when broken (wrong JDK, banned dependency, unpinned plugin, `System.out` in code, a planted secret). Section 7 lists the negative tests.
3. The version spike's results are pinned in `build/pfos-parent/pom.xml` and recorded in `validation-results.md` and ADR-016.

## 2. Scope

| In scope                                                | Out of scope (owner task)                                           |
| ------------------------------------------------------- | ------------------------------------------------------------------- |
| Monorepo folder layout (16 §1) with placeholder READMEs | Common package code (TASK-PLAT-002)                                 |
| Maven Wrapper with pinned version + SHA-256             | Docker Compose, Makefile, Postgres init (TASK-PLAT-003)             |
| Root aggregator POM + `pfos-parent` POM                 | GitHub Actions CI (TASK-PLAT-004)                                   |
| **Version spike** and pinned versions                   | Any service module                                                  |
| Maven Enforcer rules                                    | Code coverage (JaCoCo) setup (TASK-PLAT-004)                        |
| ArchUnit wired in, with general rules                   | Finance-specific ArchUnit rules (`FinanceArchRules`, TASK-PLAT-002) |
| `.editorconfig`, `.gitattributes`, `.gitignore`         | Frontend / Python worker tooling (S5, S7)                           |
| gitleaks pre-commit hook + allow-list                   |                                                                     |
| `README.md` build section, `CONTRIBUTING.md`            |                                                                     |

## 3. Version picture (checked 2026-12-04) and the spike

The spike's job is to pin exact versions after a real build. The table gives it a starting point, checked against public release notes on 2026-12-04.

| Component                                     | Candidate                                  | Fallback                       | Evidence (checked 2026-12-04)                                                         |
| --------------------------------------------- | ------------------------------------------ | ------------------------------ | ------------------------------------------------------------------------------------- |
| JDK                                           | **25 LTS** (Temurin)                       | 21 LTS                         | Spring Boot 4.2 supports Java 17 up to and including 26                               |
| Spring Boot                                   | **4.2.x** (4.2.0 GA, 19 Nov 2026)          | 4.1.x (4.1.2)                  | 4.0 open-source support ends Dec 2026, so 4.0 is not considered                       |
| Spring Cloud                                  | **2026.0.x** "Paddington" (GA 20 Nov 2026) | 2025.1.x (supports Boot 4.1.2) | Needed for the gateway (Spring Cloud Gateway)                                         |
| springdoc-openapi                             | **3.x** (latest seen 3.1.1, Oct 2026)      | —                              | springdoc 3 is the line for Boot 4. Boot 4.2 compatibility must be shown by the spike |
| Testcontainers                                | managed by Boot (2.0.x line)               | —                              | 2.x renamed modules to `testcontainers-*` and dropped JUnit 4 rules                   |
| Flyway, PostgreSQL JDBC                       | managed by Boot                            | —                              | Spike checks the `flyway-database-postgresql` module against PostgreSQL 17            |
| Maven                                         | **3.9.x** via wrapper                      | —                              | Maven 4 is still a release candidate (rc-6), so not used                              |
| ArchUnit, gitleaks, Enforcer/Surefire plugins | latest stable at spike time                | —                              | Pinned in the parent POM and `.pre-commit-config.yaml`                                |

Sources: [Spring Boot 4.2 system requirements](https://docs.spring.io/spring-boot/4.2/system-requirements.html) · [Spring Boot 4.2 support dates](https://endoflife.ai/spring-boot/4.2) · [spring.io release blog (Spring Cloud 2026.0.0 GA)](https://spring.io/blog/category/releases) · [Spring Cloud 2025.1.4 notes](https://spring.io/blog/2026/10/23/spring-cloud-2025-1-4-has-been-released/) · [springdoc-openapi](https://github.com/springdoc/springdoc-openapi) · [Testcontainers for Java](https://java.testcontainers.org/) · [Maven 4.0.0-rc-6 notes](https://maven.apache.org/docs/4.0.0-rc-6/release-notes.html)

**Spike method (throwaway folder `spike/`, deleted after):**

1. One module with `spring-boot-starter-webmvc`, `springdoc-openapi-starter-webmvc-ui`, Flyway + PostgreSQL, and a `@Testcontainers` PostgreSQL integration test that runs one migration.
2. A second module with `spring-cloud-starter-gateway-server-webflux` (the gateway's stack) that starts and serves one route.
3. Run `./mvnw -B verify` on JDK 25.

**Decision rule (written down before running, so the result decides, not taste):**

- All green on Boot 4.2 + JDK 25 → pin those.
- A blocker in a library on Boot 4.2 (most likely springdoc or the gateway, because 4.2 is two weeks old) → switch the whole set to Boot 4.1.x + Spring Cloud 2025.1.x and record the blocker with an issue link.
- A blocker on JDK 25 (a Maven plugin or library that can't read Java 25 class files) → JDK 21, same recording.
- Timebox 1.5 h. If it isn't settled by then, take the fallback set and note why.

## 4. Design decisions

### D1 · Separate aggregator POM and parent POM

- **Root `pom.xml`** (`pfos-root`, packaging `pom`) only lists modules. It is how `./mvnw verify` builds everything.
- **`build/pfos-parent/pom.xml`** holds versions, plugin management and Enforcer rules. Every module inherits it, including `finance-common`.
- **Why separate:** `finance-common` is released on its own version line (04b §4). If the root were also the parent, the common package would be tied to the root's version.
- **Rejected:** a single root POM that is both aggregator and parent. It is simpler at first, but it couples every version together.

### D2 · `pfos-parent` inherits `spring-boot-starter-parent`

- **Chosen:** `pfos-parent` → `spring-boot-starter-parent:<pinned>`. It imports `spring-cloud-dependencies` as a BOM, and pins only what Boot does not manage (springdoc, ArchUnit, later jqwik and picocli).
- **Why:** Boot's parent gives correct plugin defaults that are easy to forget, most importantly compiling with `-parameters`. Without that flag, Spring cannot read method parameter names, and `@PathVariable`/`@RequestParam` without explicit names break at runtime.
- **Rejected:** importing only `spring-boot-dependencies` as a BOM. It is more flexible, but all of Boot's plugin defaults would have to be copied by hand.

### D3 · Version and release discipline (NFR-MNT-002)

- `pfos-parent` is released as `1.0.0` (installed to the local repository, later GitHub Packages) at the end of this task. Changes after that get a new version.
- Services pin released versions of `pfos-parent` and `finance-common`, never SNAPSHOT. The Enforcer rule `requireReleaseDeps` (including the parent) runs in a `release-check` profile that CI turns on for `main` (TASK-PLAT-004).
- **Order this creates (a gotcha, written down now):** a service cannot build until `finance-common 1.0.0` is installed. So TASK-PLAT-002 must finish with `make common-release VERSION=1.0.0` before TASK-AUTH-001 starts. On a fresh machine, `make setup` (TASK-PLAT-003) runs `./mvnw -f shared/finance-common install` first.

### D4 · Enforcer rules (in `pfos-parent`, run in the `validate` phase)

| Rule                                | Setting                                                                                          | Why                                                   |
| ----------------------------------- | ------------------------------------------------------------------------------------------------ | ----------------------------------------------------- |
| `requireMavenVersion`               | `[3.9,4)`                                                                                        | The wrapper pins 3.9.x. Maven 4 is not GA             |
| `requireJavaVersion`                | `[25,26)` (or `[21,22)` if the spike falls back)                                                 | Everyone builds with the same JDK                     |
| `requirePluginVersions`             | on                                                                                               | Builds are reproducible; no silently floating plugins |
| `banDuplicatePomDependencyVersions` | on                                                                                               | Catches copy-paste mistakes in POMs                   |
| `dependencyConvergence`             | on; if Boot-managed noise appears, switch to `requireUpperBoundDeps` and document each exclusion | Same library, one version                             |
| `bannedDependencies`                | `junit:junit`, `commons-logging`, `log4j:log4j`, `javax.*` (Jakarta only)                        | JUnit 5 only; one logging stack; Jakarta EE 11        |
| `requireNoRepositories`             | on (Maven Central only)                                                                          | No dependency comes from an unknown repository        |
| `requireReleaseDeps`                | profile `release-check` only                                                                     | NFR-MNT-002 on `main`                                 |

### D5 · ArchUnit wired in now, finance rules later

- `archunit-junit5` is managed in `pfos-parent`.
- A tiny `build/canary` module has one ArchUnit test using ArchUnit's own general rules: no `java.util.logging`, no `System.out`/`System.err`, no field injection.
- **Why a canary module:** it proves the parent POM (compile, test, ArchUnit, Enforcer) works before any real module exists. It is removed once TASK-PLAT-002's demo service covers the same ground.
- `FinanceArchRules` (no float/double in money code, layering) stays in the common package as designed (04b §2.2).

### D6 · Repository hygiene

- `.editorconfig`: UTF-8, LF, 4 spaces for Java, 2 spaces for YAML/JSON/TS, final newline.
- `.gitattributes`: `* text=auto eol=lf`; `mvnw.cmd` and `*.cmd` keep `eol=crlf`; binary types marked.
- `.gitignore`: `target/`, IDE folders, `.env`, `deploy/secrets/`, `*.age` key files, `*.key`, `work/**/code-draft/` build output.
- `.mvn/wrapper/maven-wrapper.properties` sets `distributionSha256Sum`, so a tampered Maven download fails.
- gitleaks via the `pre-commit` framework, version pinned (`rev:`), with `.gitleaks.toml` allow-listing only explicit test-fixture paths. CI runs the same scan later (TASK-PLAT-004), because a local hook can be skipped.

## 5. Repository layout created by this task

text

```text
pfos/
├── pom.xml                       pfos-root (aggregator only)
├── mvnw  mvnw.cmd  .mvn/wrapper/maven-wrapper.properties
├── .mvn/maven.config             --no-transfer-progress
├── build/
│   ├── pfos-parent/pom.xml       versions, plugins, Enforcer
│   └── canary/                   proof-of-build module (temporary)
├── shared/  services/  workers/  frontend/  deploy/  tests/  tools/  work/
│                                 (README.md placeholders, per 16 §1)
├── docs/                         existing specification
├── .editorconfig  .gitattributes  .gitignore
├── .pre-commit-config.yaml  .gitleaks.toml
├── .java-version / .sdkmanrc     JDK 25 (or 21)
├── README.md  CONTRIBUTING.md
```

## 6. Implementation plan (each step ends at a check)

| # | Step                                                                                                                      | Est.  | Check (observable)                                                                                                   |
| - | ------------------------------------------------------------------------------------------------------------------------- | ----- | -------------------------------------------------------------------------------------------------------------------- |
| 1 | Version spike (§3)                                                                                                        | 1.5 h | `./mvnw -B verify` green in `spike/` on the chosen set; versions and any blockers written to `validation-results.md` |
| 2 | `git init`, folder layout, wrapper (Maven 3.9.x + SHA-256), root + parent POMs                                            | 1 h   | `./mvnw -B validate` → BUILD SUCCESS; `./mvnw -v` shows the pinned Maven and JDK                                     |
| 3 | Enforcer rules (D4)                                                                                                       | 0.5 h | `validate` green; negative tests TEST-PLAT-002…004 fail as expected                                                  |
| 4 | `build/canary` + ArchUnit general rules                                                                                   | 0.5 h | `./mvnw -B verify` green; TEST-PLAT-005 fails as expected                                                            |
| 5 | Hygiene files + gitleaks pre-commit                                                                                       | 0.5 h | `pre-commit run --all-files` clean; TEST-PLAT-006 blocks a planted secret                                            |
| 6 | Docs: README build section, CONTRIBUTING, ADR-016 versions → pinned, `validation-results.md`; install `pfos-parent 1.0.0` | 0.5 h | Clean clone into a temp folder → TEST-PLAT-001 green; build time recorded                                            |

Each green step is committed with its check as the commit message (16 §2).

## 7. Tests and acceptance

| ID            | Test                                                                             | Expected                                                             |
| ------------- | -------------------------------------------------------------------------------- | -------------------------------------------------------------------- |
| TEST-PLAT-001 | Fresh clone into an empty folder, JDK 25, `./mvnw -B verify`                     | BUILD SUCCESS; build time recorded as the baseline                   |
| TEST-PLAT-002 | Run with JDK 21 on `PATH` (or `JAVA_HOME`)                                       | Fails in `validate` with the `requireJavaVersion` message            |
| TEST-PLAT-003 | Add `junit:junit` to the canary                                                  | Fails with `bannedDependencies`                                      |
| TEST-PLAT-004 | Add a plugin without a version                                                   | Fails with `requirePluginVersions`                                   |
| TEST-PLAT-005 | Add `System.out.println` to a canary class                                       | ArchUnit test fails and names the class                              |
| TEST-PLAT-006 | Commit a file containing a fake AWS access key pattern                           | The pre-commit hook blocks the commit                                |
| TEST-PLAT-007 | `./mvnw -B -pl build/canary -am verify`                                          | Builds in isolation (the NFR-MNT-001 pattern later used per service) |
| TEST-PLAT-008 | Compare parent POM properties with the versions table in `validation-results.md` | They match exactly                                                   |

No Postman tests: this task has no API.

## 8. Security review

- **Secrets:** gitleaks before every commit; `.env`, `deploy/secrets/` and key files are git-ignored. A local hook can be bypassed (`--no-verify`), so CI repeats the scan (TASK-PLAT-004).
- **Supply chain:** Maven Central only (`requireNoRepositories`); the wrapper's SHA-256 is pinned; every plugin version is pinned. Dependency vulnerability scanning arrives with CI (Trivy, OWASP Dependency-Check).
- **No credentials in the build:** nothing in the POMs needs a token. Publishing to GitHub Packages later uses CI secrets, never committed settings.

## 9. Edge cases and gotchas

- **Windows checkouts:** `.gitattributes` keeps shell scripts LF and `mvnw.cmd` CRLF, so `./mvnw` doesn't fail with `bad interpreter`.
- **First build needs internet** (Maven Central). After that, builds work offline (`-o`). Documented in the README.
- **Someone has Maven 4 installed:** they must use `./mvnw`; a global `mvn` 4.x fails the Enforcer rule with a clear message.
- **JDK 25 and plugins:** older Surefire/JaCoCo versions can't read Java 25 class files. The spike checks Surefire; JaCoCo is checked when CI adds it.
- **Spring Boot 4.2 is new** (released 19 Nov 2026): third-party starters may lag. That's why the spike has a written fallback rule.

## 10. Performance notes

- Record a cold build time (empty `~/.m2`) and a warm build time in `validation-results.md` as the baseline for later sprints.
- Parallel builds (`-T 1C`) are deferred until there are several service modules worth parallelising.

## 11. Definition of Done (16 §6, tailored)

- [ ] Requirements listed (above)
- [ ] This design + plan approved
- [ ] Spike result recorded with versions and blockers
- [ ] Steps 1–6 committed, each with its check
- [ ] TEST-PLAT-001…008 executed, with output summaries in `validation-results.md` (`Verified:` lines, never assumed)
- [ ] ADR-016 updated: pinned versions; status → Accepted after owner review
- [ ] README/CONTRIBUTING updated; diagram inventory unchanged (no diagram changes in this task)
- [ ] Not applicable: migrations, API contract, Postman, observability

## 12. Owner input needed

- **Stage 0 approval** (README §6) before step 1 starts. This page is design only.
- **OS of the build machine** (macOS, Windows or Linux), so the JDK install line in CONTRIBUTING is right. The design works on all three.