package com.pfos.canary;

/**
 * Minimal production class so ArchUnit has compiled bytecode to verify.
 */
public final class CanaryMarker {

    private CanaryMarker() {
    }

    public static String status() {
        return "ok";
    }
}
