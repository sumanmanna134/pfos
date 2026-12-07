# Changelog — `finance-common`

All notable releases of `com.pfos:finance-common` (`finance-common-core`, `finance-common-spring-boot-starter`, `finance-common-test`, and `common-demo-service`) are documented here.

## `1.0.0` (2026-12-07)

Initial stable release of the shared PFOS platform foundation (`pfos-parent` `1.2.0`, Java `25`, Spring Boot `4.2.0`).

### Included Modules & Capabilities
- **`finance-common-core`:**
  - Standard API envelopes (`ApiResponse`, `ApiMeta`), domain-neutral `CommonErrorCode` / `ErrorCategory`, and field error details.
  - Exact integer-minor `Money` value type with jqwik property tests and `PrefixedUlid` / `PathIds` utilities.
  - Sensitive data masking (`SensitiveDataMasker`), `IdempotencyPrimitives`, and ArchUnit rules (`CoreArchitectureTest`, `GeneralCodingRulesTest`).
- **`finance-common-spring-boot-starter`:**
  - `PfosWebAutoConfiguration`, `GlobalExceptionHandler`, `ErrorResponseFactory`, and `RequestContextFilter` (`requestId` / `correlationId` MDC propagation).
  - Postgres-backed `@Idempotent` support (`PfosIdempotencyAutoConfiguration`, `IdempotencyCleanupJob`) with expired-record reclaim, lock-timeout `409 REQUEST_IN_PROGRESS`, and duplicate-completion guards.
  - OAuth2 Bearer JWT resource-server defaults with separate permit-all actuator chain (`/actuator/health`, `/actuator/prometheus`).
  - `PfosLoggingDefaults` (`EnvironmentPostProcessor`) enabling structured ECS JSON logging and masked message/error fields by default.
- **`finance-common-test`:**
  - Shared `FinanceArchRules`, `ErrorCodeConformance`, JWT test token helpers, and digest-pinned `PostgresFixture` (`postgres:17-trixie@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9`).
