package com.pfos.common.error;

public interface ErrorCode {
    String code();
    ErrorCategory category();
    int httpStatus();
    boolean retryable();
    String defaultMessage();
}
