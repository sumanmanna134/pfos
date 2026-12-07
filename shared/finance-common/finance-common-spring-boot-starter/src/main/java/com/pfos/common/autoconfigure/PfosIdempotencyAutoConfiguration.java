package com.pfos.common.autoconfigure;

import com.pfos.common.idempotency.IdempotencyAspect;
import com.pfos.common.idempotency.IdempotencyCleanupJob;
import com.pfos.common.idempotency.JdbcIdempotencyStore;
import com.pfos.common.time.ClockProvider;
import com.pfos.common.web.ErrorResponseFactory;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@AutoConfiguration(
        after = PfosWebAutoConfiguration.class,
        afterName = {
                "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
                "org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration",
                "org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration"
        })
@ConditionalOnBean({DataSource.class, TransactionTemplate.class})
@EnableScheduling
public class PfosIdempotencyAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public JdbcIdempotencyStore jdbcIdempotencyStore(JdbcTemplate jdbcTemplate) {
        return new JdbcIdempotencyStore(jdbcTemplate);
    }

    @Bean
    @ConditionalOnMissingBean
    public IdempotencyAspect idempotencyAspect(
            JdbcIdempotencyStore store,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper,
            ErrorResponseFactory errorResponseFactory,
            ClockProvider clockProvider,
            PfosCommonProperties properties) {
        return new IdempotencyAspect(
                store, transactionTemplate, objectMapper, errorResponseFactory, clockProvider, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(
            prefix = "pfos.idempotency",
            name = "cleanup-enabled",
            havingValue = "true",
            matchIfMissing = true)
    public IdempotencyCleanupJob idempotencyCleanupJob(
            JdbcIdempotencyStore store,
            ClockProvider clockProvider,
            PfosCommonProperties properties) {
        return new IdempotencyCleanupJob(store, clockProvider, properties);
    }
}
