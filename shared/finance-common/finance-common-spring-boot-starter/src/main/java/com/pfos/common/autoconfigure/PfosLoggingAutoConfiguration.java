package com.pfos.common.autoconfigure;

import com.pfos.common.logging.LogSafe;
import com.pfos.common.logging.PfosStructuredLoggingCustomizer;
import com.pfos.common.masking.SensitiveDataMasker;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

@AutoConfiguration(after = PfosCommonPropertiesAutoConfiguration.class)
public class PfosLoggingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public SensitiveDataMasker sensitiveDataMasker() {
        return new SensitiveDataMasker();
    }

    @Bean
    @ConditionalOnMissingBean
    public LogSafe logSafe(SensitiveDataMasker masker) {
        return new LogSafe(masker);
    }

    @Bean
    @ConditionalOnMissingBean
    public PfosStructuredLoggingCustomizer pfosStructuredLoggingCustomizer(SensitiveDataMasker masker) {
        return new PfosStructuredLoggingCustomizer(masker);
    }
}
