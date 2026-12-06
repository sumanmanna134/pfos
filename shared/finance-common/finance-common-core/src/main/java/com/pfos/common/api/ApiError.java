package com.pfos.common.api;

import com.pfos.common.error.ErrorCategory;

import java.time.Instant;
import java.util.List;

public record ApiError(String code, ErrorCategory category, String message, boolean retryable, List<FieldErrorDetail> details) {
    public ApiError{
        details = details ==null?List.of():List.copyOf(details);
    }

    public ApiError(String code, ErrorCategory category, String message,boolean retryable){
        this(code, category, message, retryable, List.of());
    }
}
