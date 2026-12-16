package com.pfos.identity.security;


import java.util.Objects;

public record SecurityEventCommand (
    String userId,
    SecurityEventType type,
    SecurityEventResult result,
    String reasonCode,
    String clientIp,
    String userAgent
){

    public SecurityEventCommand {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(result, "result must not be null");
    }
}
