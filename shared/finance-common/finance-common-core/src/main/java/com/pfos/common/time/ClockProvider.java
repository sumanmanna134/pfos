package com.pfos.common.time;

import java.time.Clock;
import java.time.Instant;

@FunctionalInterface
public interface ClockProvider {
    Clock clock();
    default Instant now(){
        return clock().instant();
    }
}
