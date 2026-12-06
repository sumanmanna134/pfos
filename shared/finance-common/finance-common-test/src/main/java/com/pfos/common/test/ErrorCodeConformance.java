package com.pfos.common.test;

import com.pfos.common.error.ErrorCode;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

public final class ErrorCodeConformance {

    private static final Pattern UPPER_SNAKE = Pattern.compile("^[A-Z][A-Z0-9_]*$");

    private ErrorCodeConformance() {
    }

    @SafeVarargs
    public static void verify(Class<? extends Enum<?>>... enumClasses) {
        Set<String> seenCodes = new HashSet<>();
        for (Class<? extends Enum<?>> enumClass : enumClasses) {
            if (!ErrorCode.class.isAssignableFrom(enumClass)) {
                throw new AssertionError(enumClass.getName() + " must implement ErrorCode");
            }
            for (Enum<?> constant : enumClass.getEnumConstants()) {
                ErrorCode ec = (ErrorCode) constant;
                if (!UPPER_SNAKE.matcher(ec.code()).matches()) {
                    throw new AssertionError("Error code must be UPPER_SNAKE_CASE: " + ec.code());
                }
                if (!seenCodes.add(ec.code())) {
                    throw new AssertionError("Duplicate error code across enums: " + ec.code());
                }
                if (!ec.category().allowedStatuses().contains(ec.httpStatus())) {
                    throw new AssertionError(
                            "HTTP status " + ec.httpStatus() + " not allowed for category " + ec.category() + " on " + ec.code());
                }
            }
        }
    }
}
