package com.pfos.common.error;

public enum CommonErrorCode implements ErrorCode {
    VALIDATION_FAILED(ErrorCategory.VALIDATION, 400, false, "Request validation failed"),
    REQUEST_MALFORMED(ErrorCategory.VALIDATION, 400, false, "Request body or parameter is malformed"),
    IDEMPOTENCY_KEY_REQUIRED(ErrorCategory.VALIDATION, 400, false, "Idempotency-Key header is required and must be <=64 chars"),
    METHOD_NOT_ALLOWED(ErrorCategory.VALIDATION, 405, false, "HTTP method is not supported"),
    NOT_ACCEPTABLE(ErrorCategory.VALIDATION, 406, false, "Requested Media type is not acceptable"),
    PAYLOAD_TOO_LARGE(ErrorCategory.VALIDATION, 413, false, "Request payload exceeds maximum allowed size"),
    MEDIA_TYPE_NOT_SUPPORTED(ErrorCategory.VALIDATION, 415, false, "Content-Type media type is not supported"),
    AUTH_TOKEN_INVALID(ErrorCategory.AUTHENTICATION, 401, false, "Authentication token is missing or invalid"),
    AUTH_TOKEN_EXPIRED(ErrorCategory.AUTHENTICATION, 401, false, "Authentication token has expired"),
    ACCESS_DENIED(ErrorCategory.AUTHORIZATION, 403, false, "Access os denied"),
    RESOURCE_NOT_FOUND(ErrorCategory.NOT_FOUND, 404, false, "Access is denied"),
    VERSION_CONFLICT(ErrorCategory.CONFLICT, 409, false, "Resource version conflict"),
    REQUEST_IN_PROGRESS(ErrorCategory.CONFLICT, 409, true, "An identical request is currently in progress"),
    IDEMPOTENCY_KEY_REUSED(ErrorCategory.BUSINESS, 422, false, "Idempotency-Key was already used with a different request"),
    CURRENCY_MISMATCH(ErrorCategory.BUSINESS, 422, false, "Currencies do not match"),
    CURRENCY_NOT_SUPPORTED(ErrorCategory.BUSINESS, 422, false, "Currency is not supported"),
    RATE_LIMITED(ErrorCategory.RATE_LIMIT, 429, true, "Rate limit exceeded"),
    DOWNSTREAM_TIMEOUT(ErrorCategory.EXTERNAL, 504, true, "Downstream service timed out"),
    DOWNSTREAM_INVALID_RESPONSE(ErrorCategory.EXTERNAL, 502, true, "Downstream service returned an invalid response"),
    MAINTENANCE_IN_PROGRESS(ErrorCategory.EXTERNAL, 503, true, "Service is temporarily in maintenance"),
    DATABASE_UNAVAILABLE(ErrorCategory.INTERNAL, 503, true, "Database is temporarily unavailable"),
    INTERNAL_SERVER_ERROR(ErrorCategory.INTERNAL, 500, false, "An unexpected internal error occurred");

    private final ErrorCategory errorCategory;
    private final int httpStatus;
    private final boolean retryable;
    private final String defaultMessage;

    CommonErrorCode(ErrorCategory errorCategory, int httpStatus, boolean retryable, String defaultMessage) {
        this.errorCategory = errorCategory;
        this.httpStatus = httpStatus;
        this.retryable = retryable;
        this.defaultMessage = defaultMessage;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public ErrorCategory category() {
        return errorCategory;
    }

    @Override
    public int httpStatus() {
        return httpStatus;
    }

    @Override
    public boolean retryable() {
        return retryable;
    }

    @Override
    public String defaultMessage() {
        return defaultMessage;
    }
}
