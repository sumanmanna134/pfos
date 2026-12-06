package com.pfos.common.api;

import java.time.Instant;

public record ApiMeta(
    String requestId,
    String correlationId,
    Instant timestamp,
    String version,
    PageMeta page
) {
    public ApiMeta(String requestId, String correlationId, Instant timestamp, String version) {
        this(requestId, correlationId, timestamp,version, null);
    }
}
