package com.pfos.common.error;

import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class CommonErrorCodeConformanceTest {

    private static final Pattern UPPER_SNAKE = Pattern.compile("^[A-Z][A-Z0-9_]*$");

    @Test
    void commonErrorCodesConformToStandard() {
        Set<String> names = new java.util.HashSet<>();
        for (CommonErrorCode code : CommonErrorCode.values()) {
            assertThat(code.code()).matches(UPPER_SNAKE);
            assertThat(names.add(code.code())).isTrue();
            assertThat(code.category().allowedStatuses()).contains(code.httpStatus());
            assertThat(code.defaultMessage()).isNotBlank();
        }
    }
}
