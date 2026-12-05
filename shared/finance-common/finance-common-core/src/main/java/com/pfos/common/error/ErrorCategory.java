package com.pfos.common.error;

import java.util.Set;

public enum ErrorCategory {
    VALIDATION(Set.of(400,405,406,413,415), false),
    AUTHENTICATION(Set.of(401), false),
    AUTHORIZATION(Set.of(403), false),
    NOT_FOUND(Set.of(404), false),
    CONFLICT(Set.of(409), false),
    BUSINESS(Set.of(422), false),
    RATE_LIMIT(Set.of(429), false),
    EXTERNAL(Set.of(502, 503, 504), true),
    INTERNAL(Set.of(500, 503), false);
    private final Set<Integer> allowedStatuses;
    private final boolean defaultRetryable;


    ErrorCategory(Set<Integer> allowedStatuses, boolean defaultRetryable) {
        this.allowedStatuses = allowedStatuses;
        this.defaultRetryable = defaultRetryable;
    }

    public Set<Integer> allowedStatuses() {
        return allowedStatuses;
    }

    public boolean isDefaultRetryable() {
        return defaultRetryable;
    }
}
