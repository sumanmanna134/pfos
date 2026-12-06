# PFOS `finance-common`

Shared platform library providing API envelopes, `CommonErrorCode`, `Money`, `PrefixedUlid`/`PathIds`, structured ECS logging + masking, OAuth2 Bearer JWT resource-server defaults, and Postgres-backed `@Idempotent` support.

## Usage Notes

1. **Idempotent endpoints (`N6`):** Prefer returning `ResponseEntity<ApiResponse<T>>` from `@Idempotent` controller methods so explicit HTTP status codes (e.g. `201 Created`) and `Location` headers are preserved on replay. `@ResponseStatus` on the method is also honored as a fallback status.
2. **Scheduling (`N12`):** `PfosIdempotencyAutoConfiguration` enables Spring `@EnableScheduling` when a `DataSource` and `TransactionTemplate` are present so `IdempotencyCleanupJob` can prune expired records. Set `pfos.idempotency.cleanup-enabled=false` in a service that manages cleanup externally.
3. **Structured logging (`B3`, `N11`):** `PfosLoggingDefaults` defaults `logging.structured.format.console=ecs`, configures `PfosStructuredLoggingCustomizer`, and disables OTLP export (`management.otlp.*.export.enabled=false`) until enabled by an observability profile.
