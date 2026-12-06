package com.pfos.common.autoconfigure;

import com.pfos.common.time.ClockProvider;
import java.time.Clock;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@EnableConfigurationProperties(PfosCommonProperties.class)
public class PfosCommonPropertiesAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public Clock pfosClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean
    public ClockProvider clockProvider(Clock clock) {
        return () -> clock;
    }
}
