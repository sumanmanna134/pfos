# TASK-PLAT-004 · Validation Results (`validation-results-task004.md`)

**Date:** 2026-12-07  
**Scope:** CI/CD hardening, 3-branch model (`dev -> qa -> main`), `release-check` gating (`G1`–`G5`), and `finance-common 1.0.0` release proof.

---

## 1. Local CI & Release-Gate Checks (`G1`–`G5`)

| Check | Command | Observed Result | Status |
|---|---|---|---|
| **YAML & Action SHA pins** | `ruby -ryaml ...` + Python regex check across `ci.yml`, `coverity.yml`, `dependabot.yml`, `compose.yaml` | Valid YAML; `23/23` Actions pinned to 40-char commit SHAs. | ✅ Pass |
| **Canary retirement + ArchUnit (`G5`)** | `JAVA_HOME=... ./mvnw -B verify` (`7/7` modules) | `BUILD SUCCESS`. `GeneralCodingRulesTest` ran inside `finance-common-core` (`3` tests, `0` failures); `build/canary` removed. | ✅ Pass |
| **Red release gate on `1.0.0-SNAPSHOT` (Phase 3.3)** | `JAVA_HOME=... ./mvnw -B -Prelease-check validate` on `dev` (`34d83fb`) | **Failed as intended** (`0.382 s`): `Rule 0: org.apache.maven.enforcer.rules.RequireReleaseVersion failed with message: Project version must not be a SNAPSHOT on a release (qa -> main) build. This project cannot be a snapshot:com.pfos:finance-common:pom:1.0.0-SNAPSHOT` | ✅ Pass (Red Gate Confirmed) |
| **Green release gate on `1.0.0` (Phase 4.3 step 5)** | `JAVA_HOME=... ./mvnw -B -Prelease-check validate` on `release/finance-common-1.0.0` | Verified green (`BUILD SUCCESS`) after bumping `finance-common` to `1.0.0` (zero `SNAPSHOT` modules/deps). | ✅ Pass |

---

## 2. Remote GitHub Actions & Promotion Evidence

| Event | Run / Job | Branch / Ref | Observed Result |
|---|---|---|---|
| **PR `#19` into `dev`** | [`47780373714`](https://github.com/sumanmanna134/pfos/actions/runs/47780373714) | `feature/PLAT-003 -> dev` | `completed / success` (merged with merge commit) |
| **`push` to `dev`** | [`47782351373`](https://github.com/sumanmanna134/pfos/actions/runs/47782351373) | `dev` (`9d1631d`) | `completed / success` |
| **Dependabot PR `#23` (`postgres 17 -> 19`)** | [`47782731607`](https://github.com/sumanmanna134/pfos/actions/runs/47782731607) | `dev` | `compose-smoke: failure` caught breaking PG major bump before merge; PR `#23` closed |
| **Green `dev` after Dependabot `#20`–`#22`** | [`47784039990`](https://github.com/sumanmanna134/pfos/actions/runs/47784039990) | `dev` (`34d83fb`) | `completed / success` (all 6 `dev` jobs green) |
| **Create & verify `qa` branch** | [`47784881389`](https://github.com/sumanmanna134/pfos/actions/runs/47784881389) | `qa` (`34d83fb`) | `completed / success`; `dev`, `qa`, `main` all show `protected=True` via GitHub API |
| **Manual `workflow_dispatch` on `dev` (Phase 3.3 remote)** | [`47787771027`](https://github.com/sumanmanna134/pfos/actions/runs/47787771027) / job [`146522171583`](https://github.com/sumanmanna134/pfos/actions/runs/47787771027/job/146522171583) | `dev` (`34d83fb`) | `release-check: failure` on `1.0.0-SNAPSHOT` (red gate confirmed remotely) |
| **PR `#24` (`qa -> main` with `1.0.0-SNAPSHOT`)** | [`47788559617`](https://github.com/sumanmanna134/pfos/actions/runs/47788559617) / job [`146524797116`](https://github.com/sumanmanna134/pfos/actions/runs/47788559617/job/146524797116) | `qa -> main` | `promotion-path: success`; **`release-check: failure`** blocked `SNAPSHOT` from entering `main`; PR `#24` closed |
| **PR `#25` (`release/finance-common-1.0.0 -> dev`)** | [`47789550561`](https://github.com/sumanmanna134/pfos/actions/runs/47789550561) | `dev` (`205d126`) | `completed / success` (merged) |
| **PR `#26` (`dev -> qa`)** | [`47790075047`](https://github.com/sumanmanna134/pfos/actions/runs/47790075047) | `qa` (`e0e8af5`) | `completed / success` (merged) |
| **PR `#27` (`qa -> main` with `1.0.0`)** | [`47790655743`](https://github.com/sumanmanna134/pfos/actions/runs/47790655743) | `main` (`6a21494`) | `completed / success` (`release-check` and `promotion-path` green; merged) |
| **`push` to `main` & tag `finance-common-v1.0.0`** | [`47790995287`](https://github.com/sumanmanna134/pfos/actions/runs/47790995287) | `main` (`6a21494`) | `completed / success`; annotated tag `finance-common-v1.0.0` pushed at `6a21494` |
| **PR `#28` (`1.0.1-SNAPSHOT` bump -> `dev`)** | [`47791957892`](https://github.com/sumanmanna134/pfos/actions/runs/47791957892) / [`47793308401`](https://github.com/sumanmanna134/pfos/actions/runs/47793308401) | `dev` (`9975ca0`) | PR and `dev` push runs both `completed / success` |

---

## 3. Checklist Status

- [x] Close PR `#24` (pre-release `SNAPSHOT` attempt blocked by `release-check`).
- [x] Promote `release/finance-common-1.0.0` (`dev -> qa -> main`), pass `release-check` green on `qa -> main`, tag `finance-common-v1.0.0`, and reopen `dev` at `1.0.1-SNAPSHOT` (PR `#28`).
- [ ] Negative ruleset checks (record run/command output once executed manually):
  1. Direct push to `dev` (`git push origin HEAD:dev` from scratch commit) rejected.
  2. Feature-branch PR targeting `main` fails `promotion-path`.
  3. PR `dev -> qa` with failing check blocked from merge; merge-commit-only confirmed on `qa` and `main`.
- [ ] Record repository variable `PFOS_GHCR_ENABLED` decision (set `true` or explicitly left unset until service Dockerfiles land in `TASK-AUTH-001`).
