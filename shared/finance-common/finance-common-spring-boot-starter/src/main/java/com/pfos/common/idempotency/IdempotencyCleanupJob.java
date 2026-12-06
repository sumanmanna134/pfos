package com.pfos.common.idempotency;

import com.pfos.common.autoconfigure.PfosCommonProperties;
import com.pfos.common.time.ClockProvider;
import org.springframework.scheduling.annotation.Scheduled;

public class IdempotencyCleanupJob {

    private final JdbcIdempotencyStore store;
    private final ClockProvider clockProvider;
    private final PfosCommonProperties properties;

    public IdempotencyCleanupJob(
            JdbcIdempotencyStore store,
            ClockProvider clockProvider,
            PfosCommonProperties properties) {
        this.store = store;
        this.clockProvider = clockProvider;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${pfos.idempotency.cleanup-interval:PT1H}")
    public void purgeExpired() {
        int batchSize = properties.getIdempotency().getCleanupBatchSize();
        while (store.deleteExpiredBatch(clockProvider.now(), batchSize) == batchSize) {
            // Drain expired rows in bounded batches to avoid long table locks.
        }
    }
}
