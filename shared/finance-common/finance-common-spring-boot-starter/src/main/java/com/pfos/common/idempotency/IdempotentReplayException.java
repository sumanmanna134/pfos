package com.pfos.common.idempotency;

public class IdempotentReplayException extends RuntimeException {

    private final int status;
    private final String responseBodyJson;
    private final String location;

    public IdempotentReplayException(int status, String responseBodyJson, String location) {
        super("Idempotent replay");
        this.status = status;
        this.responseBodyJson = responseBodyJson;
        this.location = location;
    }

    public int status() {
        return status;
    }

    public String responseBodyJson() {
        return responseBodyJson;
    }

    public String location() {
        return location;
    }
}
